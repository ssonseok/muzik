# 배포 (EC2 한 대 + Docker Compose)

구성: `caddy`(HTTPS·도메인) → `app`(Spring Boot) → `db`(MySQL 8.0). DB 는 포트를 열지 않고 compose 내부 네트워크로만 접근한다.
운영 설정은 `application-prod.properties`(환경변수만 사용, 기본값 없음). 비밀값은 `.env` 에만 두고 git 에 올리지 않는다.

## 로컬 확인
```
cp .env.example .env      # 값 채우기 (JWT_SECRET: openssl rand -base64 48)
docker compose up -d --build
https://localhost         # 자체 서명 인증서 경고는 정상
docker compose down -v    # 데이터까지 지우기
```

## EC2 (수동 배포)
1. Ubuntu 서버에 Docker 설치, 보안 그룹은 22(내 IP만)·80·443 만 연다.
2. `git clone` → `.env` 작성 (`DOMAIN=test.suckerson.shop` 처럼 실제 도메인) → `docker compose up -d --build`.
3. 도메인 DNS A 레코드를 서버의 Elastic IP 로 연결하면 Caddy 가 인증서를 자동 발급한다.
4. 새 코드 반영: `git pull && docker compose up -d --build`.

## 기존 DB 이전
- 새 테이블은 `ddl-auto=update` 가 만든다. 옛 노래 퀴즈 기록은 `docs/migration/muzik-legacy-records.sql` 을 1회 실행 (파일 상단 확인 쿼리 먼저).
- 로컬 MySQL 8.0 컨테이너에서 가짜 옛 기록 3판(동점 포함)으로 이관 결과를 검증했다.

## 백업·복구
- `deploy/backup.sh` 가 DB 를 덤프해 `~/backups/muzik-날짜.sql.gz` 로 저장하고 14일 지난 것을 지운다. 실패하면 쓰다 만 파일을 남기지 않고 오류 코드로 끝난다.
- 서버 cron 으로 매일 새벽 4시에 실행: `0 4 * * * /home/ubuntu/muzik/deploy/backup.sh >> /home/ubuntu/backup.log 2>&1`
- 복구: `zcat 백업파일.sql.gz | docker compose exec -T db sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" muzik'`
- 같은 서버 디스크에만 두면 서버가 사라질 때 같이 잃으므로, 중요해지면 S3 로 복사한다 (다음 단계).

## 모니터링 (Prometheus + Grafana)

앱은 관리 포트 `8081`(`/actuator/prometheus`)로 지표를 내보낸다. 이 포트는 Caddy 가 프록시하지 않아 인터넷에서는 보이지 않는다.

```
docker compose -f docker-compose.yml -f docker-compose.monitoring.yml up -d
```

- Grafana: `http://localhost:3000` (계정 `admin`, 비밀번호는 `.env` 의 `GRAFANA_PASSWORD`, 없으면 `admin`) → 대시보드 "muzik 서버 개요"
- Prometheus: `http://localhost:9090`
- 서버(EC2)에서는 두 포트 모두 `127.0.0.1` 에만 열려 있다. DB 와 같은 방식으로 SSH 터널로 접속한다:
  `ssh -i <키> -L 3000:localhost:3000 ubuntu@<서버IP>` 후 브라우저에서 `http://localhost:3000`
- 대시보드: RPS, p50/p95/p99, 5xx, 느린 API 상위 5, CPU, 힙, DB 커넥션 풀(사용/대기/최대), 커넥션 획득 시간, GC, 스레드
- 운영 서버(t3.small)에는 메모리가 빠듯하다. 상시 켜 두지 말고 측정할 때만 띄우거나, 부하 테스트용 별도 환경에서 쓴다.
