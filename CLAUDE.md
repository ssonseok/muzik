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

- Tests: auth/authz tests under `src/test/java/son/suck/muzik/{config,service}` run without a DB (`@WebMvcTest` + `@Import(SecurityConfig, JwtTokenProvider)`, or plain Mockito; fixtures in `support/Fixtures`, `support/TestTokens`). `MuzikApplicationTests` (context load) needs a live DB; `src/test/java/mafia/MafiaGameTest.java` is fully commented out. To run only DB-free tests: `./gradlew test --tests "son.suck.muzik.config.*" --tests "son.suck.muzik.service.*"`.
- Requires a MariaDB instance. `application.properties` and `application.yml` are both **git-ignored** (though `application.yml` is still tracked from before). The local `application.properties` supplies defaults (`localhost:3306/muzik`); deployment supplies env vars `SPRING_DATASOURCE_URL/USERNAME/PASSWORD`, `SPRING_JPA_HIBERNATE_DDL_AUTO`, `JWT_SECRET` (Base64). Schema is managed by `ddl-auto`, no migrations.
- Frontend is plain HTML/CSS/JS in `src/main/resources/static/` served by Spring — no build step, no framework, classic `<script>` tags (not ES modules; HTML still uses inline `onclick`). Page HTML stays at the static root (URLs unchanged); scripts live under `js/`:
  - `js/common/config.js` (always first: `SERVER_URL`, `API_BASE`, `LOGIN_PAGE_URL`, fetch wrapper with token renewal + global 401, `escapeHtml`, `readErrorMessage`, presence socket), `js/common/api.js` (`authHeaders(json)`, `stompHeaders()`, `requireLogin()`, `logout()`), `js/common/friendPanel.js` (`startFriendPanel({container, renderFriend, ...})` — fetch + 3s refresh; each lobby only supplies the row rendering).
  - `js/pages/` (index/login/signup/gameMenu/friend/mypage), `js/games/muzik/{lobby,room}.js`, `js/games/mafia/lobby.js`, `js/games/mafia/room/*.js`.
  - `fragments/{login,signup,gameMenu}.html` are partials injected into `index.html` by `navigateTo` (no charset/CSS of their own); the old root URLs redirect to `index.html?page=...` (`WebMvcConfig`).
  - Mafia room is split by feature into `state` → `dom` → `players`/`timer`/`vote`/`night`/`chat`/`phase`/`lifecycle`/`socket` → `main`. Files share top-level `const`/`let`/functions through the global scope, so **load order matters**: declarations first, and only `main.js` (loaded last) may run code at load time (event wiring + init). Other files must contain declarations only.
  - Never put user data into `innerHTML` without `escapeHtml` (prefer `textContent`); no `console.log` debugging left in committed code.
  - New game UI: `js/games/<game>/lobby.js` + `room/` following the mafia split, reuse `js/common/*` (auth, friend panel), and add the page HTML with script tags in dependency order.

## Architecture

Layered packages under `son.suck.muzik`: `controller` → `service` (interface + `*Impl` pair for every service) → `repository` (Spring Data JPA) → `domain` (entities/enums), with `dto/` for request/response and `config/` for security + WebSocket.

### Shared room model
Both games use the **same tables**: `GameRoom` (discriminated by `RoomType` enum `muzik`/`mafia`, lowercase) and `GameParticipant` (user↔room). Consequently `GameParticipant` mixes muzik fields (`currentScore`) with mafia fields (`mafiaRole`, `isAlive`, `isSoldierShieldUsed`), and `GameRoom` has muzik-only fields (`genre`, years, `musicCount`) that mafia rooms fill with dummy values via `miniGameRoomBuilder()`. `roomStatus` is the `RoomStatus` enum (`WAITING`/`PLAYING`/`END`, new rooms always start `WAITING`), mafia phase is the `GamePhase` enum. Per-game player rules live on `RoomType` (`minPlayers`/`maxPlayers`, capacity validated in the `GameRoom` constructors, start minimum via `validateStartPlayers`); `RoomType` constant names are stored lowercase in the DB, so never rename them. Friend presence is split in two: **online/offline** comes from `PresenceService` (in-memory set of open STOMP sessions per user + 5s grace after the last one closes; reset on restart), and **activity** (IN_ROOM/PLAYING) is the DB `UserStatus` (shares PK with `Users` via `@MapsId`), written only on room enter/leave and game start/end (`UserActivityService` for mafia). `PresenceService.resolveStatus` combines them for the friend list. WebSocket connect/disconnect must not write `UserStatus`. Pages without their own socket get a subscription-less presence STOMP connection from `config.js`; pages that open their own socket set `window.HAS_OWN_SOCKET = true`.

### Room lifecycle is shared: `RoomService` + `RoomChangedEvent`
**Leaving a game in progress** (seat-keeping game, i.e. mafia, status PLAYING): `RoomService.leave` does NOT delete the participant — it marks `GameParticipant.leftGame` (= dead, host handed over); the room is deleted only when no non-left participants remain. `MafiaRoomEventListener` then calls `MafiaPlayService.handleParticipantLeft` to judge the win condition immediately (rules unchanged: mafia 0 → citizens win, mafia >= citizen team → mafia wins); `checkGameEndCondition` removes `leftGame` rows when the game ends. Night actions/votes by or against departed players are ignored. Never hard-delete a participant of a running mafia game — the night/vote settlement references it (this caused the "game freezes at night" bug, pinned by `service/MafiaLeaveDuringGameTest`). `MafiaPhaseServiceImpl` wraps every settlement in `safely(...)` so an exception logs and the game moves on instead of stalling (`service/MafiaPhaseIsolationTest`).

Create / join / leave / waiting-list for **every** game go through `RoomService` (join is idempotent; leave deletes an empty room or hands host to the earliest participant — `GameRoom.participants` is `@OrderBy("id")`; a non-participant leave throws `IllegalArgumentException`, which `RoomLeaveScheduler` treats as "already left"). Game services (`GameRoomServiceImpl`, `MafiaRoomServiceImpl`) only build the game-specific `GameRoom` and map responses. `RoomService` publishes `RoomChangedEvent(roomId, roomType, CREATED|JOINED|LEFT, roomDeleted, userId, nickname)` (userId/nickname only for LEFT); per-game `@EventListener`s do the broadcasting (`MuzikRoomEventListener` → `/topic/lobby`, `MafiaRoomEventListener` → `/sub/room/{id}/participants`). Do not add lobby/participant broadcasts in controllers or schedulers. Listeners run synchronously inside the transaction on purpose (rolled-back `@DataJpaTest` transactions never fire after-commit listeners, and the broadcast content/query count are tested). A new game = `RoomType` constant + game service using `RoomService` + its own listener. Behavior is pinned by `service/RoomLifecycleTest`.

### In-progress game state lives in memory, not the DB
- muzik: `GamePlayServiceImpl.activeGames` (`Map<roomId, GameSession>`) holds the playlist, current round and skip votes.
- mafia: `MafiaPlayServiceImpl` holds night actions, nomination votes, defense votes and execution targets in `ConcurrentHashMap`s keyed by roomId; `MafiaPhaseServiceImpl.roomTimers` holds the scheduled phase task per room.
State is lost on restart and is single-instance only. Cleanup must be done explicitly when a room ends or is deleted: on `RoomChangedEvent.roomDeleted()` each game's listener clears its state **after commit** (`AfterCommit.run`) — `MafiaRoomEventListener` stops the phase timer and calls `resetGameData`, `MuzikRoomEventListener` calls `GamePlayService.closeGame` (pinned by `service/RoomCleanupTest`).

### Adding a new game
1. `RoomType` constant with min/max players (never rename existing constants — stored in DB).
2. A game service that builds its `GameRoom` (`miniGameRoomBuilder`) and delegates create/join/leave/list to `RoomService`.
3. A `@EventListener` for `RoomChangedEvent` filtered by its `RoomType`: broadcasts on join/leave, and clears its in-memory state/timers when `roomDeleted()`.
4. **Do not add game-specific columns to `GameRoom`/`GameParticipant`.** Keep in-game state in memory (like mafia/muzik) or in the game's own table. Existing game-specific columns are NOT NULL without defaults in production (`ddl-auto` never drops columns), so removing them from the entities would break inserts — leave them as they are unless doing a manual DB migration.

### Authentication & authorization
JWT (`JwtTokenProvider`, `JwtAuthenticationFilter`, principal = `UserPrincipal(userId, loginId)`). **Never take the acting user's id from the client** (no `?userId=`, no `hostUserId`/`senderId` in bodies).
- REST: everything except signup/login/static/swagger/`/ws` requires auth; controllers take `@AuthenticationPrincipal(expression = "userId") Long userId`. Unauthenticated → 401 (`HttpStatusEntryPoint`).
- STOMP: CONNECT without a valid token is rejected (`WebSocketConfig`); the token's `userId` goes into session attributes and `accessor.setUser(new StompPrincipal(userId))`. `@MessageMapping` handlers read `userId` from session attributes. muzik's `GameWebSocketController` additionally pins `roomId`/`nickname` into the session on `ENTER` and overwrites client-sent `roomId`/`sender` afterwards.
- `StompAuthorizationInterceptor`: client SEND only to `/app/**` (direct SEND to broker prefixes would be broadcast unchecked); SUBSCRIBE to `/sub/room/{id}/**` only for participants of that room; direct `/queue/**` subscribe is blocked.
- Role-private mafia messages (mafia chat, police result, soldier shield) are sent with `convertAndSendToUser(userId, "/queue/...")` to whoever currently has the role; clients subscribe once to `/user/queue/{mafia-chat|police|soldier}`.
- Token: 1h lifetime with sliding renewal — the filter returns a fresh token in `X-New-Token` when under half the lifetime remains. `js/common/config.js` wraps `window.fetch` to store that header, always send the latest token, and handle 401 globally (clear storage, go to `index.html`); it also deletes expired tokens on page load and exposes `isLoggedIn()` / `logoutUser()` (calls `POST /api/users/logout`, sets `UserStatus` OFFLINE). Pages must load `config.js` before their own script.
- Passwords are BCrypt; `UserServiceImpl.matchesAndMigrate` re-hashes legacy plaintext passwords on successful login.

### Real-time messaging
Single STOMP endpoint `/ws` (SockJS), app prefix `/app`, simple broker on `/topic`, `/sub`, `/queue` (user prefix `/user`).
- **muzik**: everything goes through one handler, `/app/game/chat`, which dispatches on `ChatMessageDto.type` (`ENTER`/`START`/`SKIP`/else = answer check) and broadcasts the result to `/topic/rooms/{roomId}`. Lobby room list is re-broadcast on `/topic/lobby` after any create/enter/leave (by `MuzikRoomEventListener`).
- **mafia**: player actions are **REST** (`/api/mafia/night/action`, `/vote/nomination`, `/vote/defense`), chat is STOMP (`/app/room/{id}/chat`, `/mafia-chat`), and server pushes go to `/sub/room/{id}/{phase|game|chat|participants|game-end}` plus the per-user queues above. Phase results are computed only by the server timer (no public "calculate" endpoint). `/participants` carries the full participant list (sent by `MafiaRoomEventListener` after join/leave); clients render it directly and derive their own host flag from it — do not go back to a signal-only broadcast that makes every client re-fetch (see `docs/performance.md`, guarded by `perf/MafiaRoomQueryCountTest`).
- Disconnect handling lives only in `WebSocketEventListener` (no transaction there). A session is "in room X" when its `roomId` session attribute is set: muzik sets it on `ENTER`, mafia on SUBSCRIBE to `/sub/room/{id}/...` (`handleSubscribe`). On disconnect `RoomLeaveScheduler.scheduleLeave` waits 5s; re-ENTER / re-subscribe to the same room cancels it (page refresh keeps the seat). The scheduler is game-agnostic (uses `RoomService.snapshot`/`leave`): if `RoomType.keepsSeatWhilePlaying()` (mafia) and the room is PLAYING, the seat is kept and re-checked every 30s until the game ends; if every participant of such a room is disconnected, all are removed at once so the room is deleted and its timers cleaned up. Leave notices/broadcasts come from the game listeners, not the scheduler (pinned by `service/RoomLeaveSchedulerTest`).

### Mafia game loop
`MafiaRoomServiceImpl.startGame` assigns roles and publishes `MafiaStartEventDto`; `MafiaPhaseServiceImpl` listens and drives a timer chain on `ThreadPoolTaskScheduler` (`SchedulerConfig`): WAITING(10s) → NIGHT(30s) → night result → DAY(30+5n s) → VOTE(15+2n s) → (DEFENSE 15s if a single top-voted target) → NIGHT …, each transition persisted via `updateRoomPhase` and broadcast to `/sub/room/{id}/phase`. `MafiaPlayServiceImpl` resolves results and calls `checkGameEndCondition` (mafia ≥ citizens, or no mafia). Several result messages are sent in `TransactionSynchronization.afterCommit` so clients don't read stale state.
