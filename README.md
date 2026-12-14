# Suckerson's AZIT

**서비스 바로가기:** [https://suckerson.shop](https://suckerson.shop)

실시간 멀티플레이 게임 3종(노래 제목 맞히기 · 마피아 · 라이어)을 제공하는 웹 서비스입니다.
설계, 개발, 배포, 운영까지 1인으로 진행했습니다.

| 성과 | 내용 |
|---|---|
| **요청 84% 감소** | 친구 목록 3초 폴링을 WebSocket 알림으로 전환 (접속자 1,000명 기준, 284 → 45 RPS) |
| **SQL 96% 감소** | 마피아 방 입장 시 N+1과 중복 조회 제거 (198 → 7개) |
| **AWS 이전** | Cloudtype → EC2 + Docker Compose, HTTPS 자동 발급 |

## Navigation

- [프로젝트 소개](#프로젝트-소개)
- [기술 스택](#기술-스택)
- [시스템 아키텍처](#시스템-아키텍처)
- [성능 개선](#성능-개선)
- [트러블슈팅](#트러블슈팅)
- [주요 구현](#주요-구현)
- [데이터베이스](#데이터베이스)
- [배포](#배포)
- [프로젝트 정보](#프로젝트-정보)

---

## 프로젝트 소개

| 게임 | 인원 | 설명 |
|---|---|---|
| 노래 제목 맞히기 | 1~8명 | 장르·발매 연도·문제 수를 정하고, YouTube로 재생되는 곡의 제목을 채팅으로 맞힙니다. |
| 마피아 | 4~12명 | 서버 타이머가 밤·낮·투표·반론 단계를 진행하고, 직업별 행동과 승패를 판정합니다. |
| 라이어 | 3~8명 | 일반 / 바보 / 스파이(5명 이상) 모드. 차례대로 설명한 뒤 투표로 라이어를 찾습니다. |

- 친구 추가, 접속 상태 표시, 게임별 전적과 승률을 제공합니다.
- 로그인 없이 이용하는 미니 서비스(룰렛, 숫자를 드래그해 합 10 만들기, Inst 설정)가 있습니다.

---

## 기술 스택

| 분류 | 기술 |
|---|---|
| Backend | Java 17, Spring Boot 3.5, Spring Security, Spring Data JPA, JWT, WebSocket/STOMP |
| Frontend | HTML, CSS, JavaScript (프레임워크 없음) |
| Database | MySQL 8.0 |
| Infra | AWS EC2, Docker Compose, Caddy (HTTPS), Cloudflare DNS |
| 측정·모니터링 | k6, Actuator, Prometheus, Grafana |
| Test | JUnit 5, Mockito, H2 |

---

## 시스템 아키텍처

```mermaid
flowchart LR
    B[브라우저] -- "HTTPS / WSS" --> C
    subgraph EC2["AWS EC2 · Docker Compose"]
        C[Caddy<br/>리버스 프록시 · 인증서 자동 발급] --> A[Spring Boot<br/>REST · STOMP]
        A --> D[(MySQL 8.0)]
        P[Prometheus<br/>측정 시에만] -. "관리 포트 8081" .-> A
        G[Grafana] -.-> P
    end
    B -. "영상 재생" .-> Y[YouTube]
```

- 인터넷에는 80/443(Caddy)만 열려 있습니다. DB와 모니터링 화면은 서버 안(127.0.0.1)에서만 접근할 수 있고 SSH 터널로 접속합니다.
- 진행 중인 게임 상태(라운드, 투표, 타이머)는 서버 메모리에 두고, 종료된 게임의 결과만 DB에 저장합니다.

---

## 성능 개선

### 1. 친구 목록 3초 폴링 → WebSocket 알림

- **문제:** 로비를 열어 두기만 해도 3초마다 친구 목록을 조회해, 접속자 수에 비례해 요청이 늘었습니다.
- **원인:** 쿼리는 이미 fetch join 1회였고, 문제는 요청의 양이었습니다.
- **해결:** 상태(접속·방 입장·게임 중)가 **바뀔 때만** 접속 중인 친구에게 알리도록 변경했습니다.

| 접속자 1,000명 | 개선 전 | 개선 후 |
|---|---:|---:|
| 초당 요청 수 | 284 | **45 (-84%)** |
| 앱 CPU (제한 120%) | 118% | **37%** |
| p95 응답 시간 | 98 ms | **8 ms** |
| CPU가 한계에 닿는 접속자 | 약 1,000명 | **약 2,500명** |

> k6 가상 부하 테스트이며, 운영 서버가 아니라 CPU·메모리를 제한한 로컬 Docker 환경에서 측정했습니다.
> 접속자 3,000명에서는 메모리 부족으로 앱이 종료되어, 다음 병목은 메모리입니다.
> 조건과 전체 결과: [docs/load-test.md](docs/load-test.md)

### 2. 마피아 방 입장 시 쿼리 폭증

- **문제:** 12명 방에 1명이 입장하면 SQL 198개와 클라이언트 재조회 HTTP 24건이 발생했습니다.
- **원인:** 참가자 → 유저 지연 로딩(N+1), "바뀌었다"는 신호만 방송해 전원이 다시 조회했습니다.
- **해결:** fetch join을 적용하고, 참가자 목록을 방송에 실어 보냈습니다.

| 입장 1회 (12명 방) | 개선 전 | 개선 후 |
|---|---:|---:|
| SQL 실행 수 | 198 | **7 (-96%)** |
| 재조회 HTTP 요청 | 24 | **0** |
| 서버 처리 시간 (평균, 로컬 DB) | 93.5 ms | **9.8 ms** |

SQL 수는 테스트(`MafiaRoomQueryCountTest`)로 고정해 다시 늘어나면 실패하도록 했습니다.
측정 방법: [docs/performance.md](docs/performance.md)

---

## 트러블슈팅

### 마피아 게임이 밤에서 멈추는 문제
- **증상:** 지목당한 사람이 밤 도중에 나가면 게임이 다음 단계로 넘어가지 않았습니다.
- **원인:** 나간 참가자의 행을 바로 삭제해, 밤 결과를 정산할 때 없는 데이터를 참조했습니다.
- **해결:** 재현 테스트를 먼저 작성한 뒤, 삭제 대신 이탈 표시를 하고 즉시 승패를 판정하도록 바꿨습니다. 단계별 정산의 예외가 게임 전체를 멈추지 않게 격리했습니다.

### 부하 테스트 수치가 실제보다 나쁘게 나온 문제
- **증상:** 개선 전 1,000명의 p95가 2.3~4.2초로 측정됐습니다.
- **원인:** 서버를 켠 직후 JVM이 JIT 컴파일에 CPU를 쓰고 있었습니다. 스레드별 CPU 시간에서 C2 컴파일러가 가장 많았습니다.
- **해결:** 예열 절차를 정하고 다시 측정했습니다. 같은 조건의 p95는 98 ms였습니다.

---

## 주요 구현

### 게임 공통 구조
- 방 생성·입장·퇴장·방장 위임을 `RoomService` 하나로 처리하고, `RoomChangedEvent`로 게임별 후처리를 분리했습니다.
- 라이어 게임은 공통 방 로직을 수정하지 않고 추가했습니다. 모드(일반/바보/스파이)는 전략 패턴으로 나눴습니다.
- 연결이 끊기면 5초를 기다린 뒤 퇴장 처리해 새로고침해도 자리가 유지됩니다.

### 서버가 진행하는 게임
- `ThreadPoolTaskScheduler`로 게임 단계를 자동 전환합니다. 결과 계산 API는 열지 않고 서버 타이머만 계산합니다.
- 역할·카드 같은 비밀 정보는 방 전체 채널이 아니라 해당 사용자에게만 전송합니다.
- 라이어 게임은 방 단위 동기화와 타이머 버전으로, 이미 끝난 단계의 예약 작업을 무시합니다.

### 인증·인가
- JWT(만료 연장 방식)와 BCrypt를 사용하고, 기존 평문 비밀번호는 로그인 시 자동으로 암호화해 이관했습니다.
- 사용자 ID는 요청 본문이 아니라 토큰에서만 읽습니다.
- WebSocket은 연결 시 토큰을 검사하고, 방 참가자만 방 채널을 구독할 수 있습니다.

### 게임 기록과 통계
- 공통 기록(`game_record`)에 게임별 상세 테이블을 1:1로 붙여, 게임이 늘어도 공통 테이블을 바꾸지 않습니다.
- 누적 통계는 `INSERT … ON DUPLICATE KEY UPDATE`로 원자적으로 갱신하고, 원본 `GROUP BY` 결과와 일치하는지 테스트합니다.
- 한 게임의 결과는 한 번만 기록됩니다.

---

## 데이터베이스

```mermaid
erDiagram
    users ||--|| user_status : "활동 상태"
    users ||--o{ user_friend : "친구"
    users ||--o{ game_participant : "참가"
    game_room ||--o{ game_participant : "참가자"
    game_room ||--o| liar_room_config : "라이어 모드"

    game_record ||--|{ game_record_player : "참가자 결과"
    users ||--o{ game_record_player : "전적"
    game_record ||--o| muzik_record_detail : ""
    game_record ||--o| mafia_record_detail : ""
    game_record ||--o| liar_record_detail : ""
    game_record_player ||--o| muzik_player_result : ""
    game_record_player ||--o| mafia_player_result : ""
    game_record_player ||--o| liar_player_result : ""

    users ||--o{ user_game_stats : "게임별 누적"
    users ||--o| muzik_user_stats : ""
    users ||--o{ muzik_genre_stats : ""
    users ||--o{ mafia_role_stats : ""
    users ||--o{ liar_role_stats : ""
```

| 구분 | 테이블 | 설명 |
|---|---|---|
| 회원 | `users`, `user_status`, `user_friend` | 계정, 활동 상태(방 입장·게임 중), 친구 관계 |
| 게임방 | `game_room`, `game_participant`, `liar_room_config` | 방 설정과 진행 상태, 참가자 |
| 기록 | `game_record`, `game_record_player`, `*_record_detail`, `*_player_result` | 끝난 게임의 공통 기록과 게임별 상세 |
| 통계 | `user_game_stats`, `*_stats` | 전적 화면용 누적 집계 |
| 콘텐츠 | `music`, `liar_word` | 퀴즈 곡, 라이어 제시어 (위 그림에서는 생략) |

---

## 배포

- **주소:** https://suckerson.shop
- **환경:** AWS EC2(Ubuntu) 1대에 Docker Compose로 `app`, `db`, `caddy` 실행
- 멀티 스테이지 Dockerfile, 비루트 컨테이너, 비밀값은 서버의 환경변수 파일에만 보관
- DB 백업 스크립트(`deploy/backup.sh`)와 복구 방법 문서화

배포와 모니터링 방법: [docs/deploy.md](docs/deploy.md)

---

## 프로젝트 정보

- **개발 기간:** 2026년 8월 ~ 현재 (개발 및 운영 중)
- **개발 인원:** 1명
- **담당:** 백엔드, 프론트엔드, DB 설계, 배포·운영 전체
