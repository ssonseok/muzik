# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

"Suckerson's AZIT" (deployed at https://suckerson.shop via Cloudtype): a solo-developed Spring Boot web service with two real-time multiplayer games — **muzik** (노래 제목 맞히기, song-title quiz over YouTube) and **mafia** — plus login-free mini pages (roulette, drag-to-sum-10). The developer communicates in Korean; code comments and user-facing messages are Korean.

## Commands

Gradle wrapper, Java 17, Spring Boot 3.5. On Windows use `.\gradlew.bat` (or `./gradlew` from Git Bash).

```
./gradlew bootRun                      # run locally (http://localhost:8080, Swagger at /swagger-ui.html)
./gradlew build                        # compile + test
./gradlew compileJava                  # fastest compile check
./gradlew test --tests "son.suck.muzik.SomeTest"            # single test class
./gradlew test --tests "son.suck.muzik.SomeTest.methodName" # single test method
```

- There is effectively no test suite: `MuzikApplicationTests` is a context-load test that needs a live DB, and `src/test/java/mafia/MafiaGameTest.java` is fully commented out.
- Requires a MariaDB instance. `application.properties` and `application.yml` are both **git-ignored** (though `application.yml` is still tracked from before). The local `application.properties` supplies defaults (`localhost:3306/muzik`); deployment supplies env vars `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`, `SPRING_JPA_HIBERNATE_DDL_AUTO`, `JWT_SECRET` (Base64). Schema is managed by `ddl-auto`, no migrations.
- Frontend is plain HTML/JS in `src/main/resources/static/` served by Spring — no build step. `config.js` sets `SERVER_URL = window.location.origin` and `API_BASE`; pages include it before their own script.

## Architecture

Layered packages under `son.suck.muzik`: `controller` → `service` (interface + `*Impl` pair for every service) → `repository` (Spring Data JPA) → `domain` (entities/enums), with `dto/` for request/response and `config/` for security + WebSocket.

### Shared room model
Both games use the **same tables**: `GameRoom` (discriminated by `RoomType` enum `muzik`/`mafia`, lowercase) and `GameParticipant` (user↔room). Consequently `GameParticipant` mixes muzik fields (`currentScore`) with mafia fields (`mafiaRole`, `isAlive`, `isSoldierShieldUsed`), and `GameRoom` has muzik-only fields (`genre`, years, `musicCount`) that mafia rooms fill with dummy values via `miniGameRoomBuilder()`. `roomStatus` is a free-form String (`"WAITING"`, `"PLAYING"`, `"END"`), while mafia phase is the `GamePhase` enum. `UserStatus` (shares PK with `Users` via `@MapsId`) tracks ONLINE/IN_ROOM/PLAYING/OFFLINE, updated from login, room enter/leave and WebSocket connect/disconnect events.

### In-progress game state lives in memory, not the DB
- muzik: `GamePlayServiceImpl.activeGames` (`Map<roomId, GameSession>`) holds the playlist, current round and skip votes.
- mafia: `MafiaPlayServiceImpl` holds night actions, nomination votes, defense votes and execution targets in `ConcurrentHashMap`s keyed by roomId; `MafiaPhaseServiceImpl.roomTimers` holds the scheduled phase task per room.
State is lost on restart and is single-instance only. Cleanup must be done explicitly when a room ends or is deleted.

### Two generations of authentication (important)
JWT (`JwtTokenProvider`, `JwtAuthenticationFilter`, principal = `UserPrincipal(userId, loginId)`) was introduced while building **mafia**; **muzik** predates it.
- **mafia** (the correct pattern to follow): REST controllers take `@AuthenticationPrincipal(expression = "userId") Long userId`; STOMP CONNECT puts the token's `userId` into session attributes (`WebSocketConfig`), and `@MessageMapping` handlers read it from `SimpMessageHeaderAccessor.getSessionAttributes()`. `MafiaWebSocketInterceptor` checks role on SUBSCRIBE to `/sub/room/{id}/mafia-chat|police|soldier`.
- **muzik / friends** (legacy, being migrated): `/api/rooms/**` and `/api/friends/**` are `permitAll` in `SecurityConfig` and take `?userId=` query params (and `hostUserId` in `CreateRoomRequest`); the STOMP game channel trusts client-sent `senderId`/`sender` in `ChatMessageDto`, and the `ENTER` message overwrites the session's `userId`. `game.js` connects STOMP without a token.
- Frontend stores `accessToken`, `userId`, `nickname` in `localStorage` (set in `login.js`). Token lifetime is 24h (`jwt.expiration`); there is no refresh token or logout endpoint.

### Real-time messaging
Single STOMP endpoint `/ws` (SockJS), app prefix `/app`, simple broker on `/topic` and `/sub`.
- **muzik**: everything goes through one handler, `/app/game/chat`, which dispatches on `ChatMessageDto.type` (`ENTER`/`START`/`SKIP`/else = answer check) and broadcasts the result to `/topic/rooms/{roomId}`. Lobby room list is re-broadcast on `/topic/lobby` after any create/enter/leave.
- **mafia**: player actions are **REST** (`/api/mafia/night/action`, `/vote/nomination`, `/vote/defense`), chat is STOMP (`/app/room/{id}/chat`, `/mafia-chat`), and server pushes go to `/sub/room/{id}/{phase|game|chat|participants|game-end|police|soldier|mafia-chat}`. `/participants` only carries the string `"UPDATE"`; clients then re-fetch the list via REST.
- Disconnect handling exists in **two** places (`WebSocketEventListener` and `GameWebSocketController.handleWebSocketDisconnectListener`), both calling `gameRoomService.leaveRoom` — keep that in mind when touching leave logic.

### Mafia game loop
`MafiaRoomServiceImpl.startGame` assigns roles and publishes `MafiaStartEventDto`; `MafiaPhaseServiceImpl` listens and drives a timer chain on `ThreadPoolTaskScheduler` (`SchedulerConfig`): WAITING(10s) → NIGHT(30s) → night result → DAY(30+5n s) → VOTE(15+2n s) → (DEFENSE 15s if a single top-voted target) → NIGHT …, each transition persisted via `updateRoomPhase` and broadcast to `/sub/room/{id}/phase`. `MafiaPlayServiceImpl` resolves results and calls `checkGameEndCondition` (mafia ≥ citizens, or no mafia). Several result messages are sent in `TransactionSynchronization.afterCommit` so clients don't read stale state.
