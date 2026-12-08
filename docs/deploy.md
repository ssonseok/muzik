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
