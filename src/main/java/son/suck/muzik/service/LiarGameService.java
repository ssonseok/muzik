package son.suck.muzik.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.LiarChatMessage;
import son.suck.muzik.dto.LiarGameEndMessage;
import son.suck.muzik.dto.LiarGameView;
import son.suck.muzik.dto.LiarPhaseMessage;
import son.suck.muzik.repository.GameParticipantRepository;
import son.suck.muzik.repository.GameRoomRepository;
import son.suck.muzik.repository.LiarRoomConfigRepository;
import son.suck.muzik.repository.LiarWordRepository;
import son.suck.muzik.session.LiarGameState;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;

/**
 * 라이어 게임 진행 엔진 (모든 모드 공통).
 *
 * 흐름: 카드 확인 -> 설명(무작위 순서, 1인 10초, 차례인 사람만 채팅) -> 토론 -> 투표
 *       -> [모드의 판정] 라이어 편 승리 / 라이어의 제시어 추측 / 스파이 제거 후 한 바퀴 더
 * 모드마다 다른 것(역할 구성·카드)은 LiarMode 가 정하고, 여기서는 진행만 한다.
 *
 * 동시성: 설명 채팅·투표·추측 요청과 단계 타이머가 동시에 들어오므로 방마다 게임 상태 객체로 동기화한다.
 * 단계가 바뀔 때마다 타이머 버전을 올려서, 일찍 끝난 단계의 옛 타이머가 늦게 실행돼도 무시한다.
 * 장애 격리: 타이머 작업이 예외로 실패하면 게임을 멈춘 채 두지 않고 방을 대기 상태로 되돌린다.
 */
@Slf4j
@Service
public class LiarGameService {

    static final Duration CARD_TIME = Duration.ofSeconds(10);
    static final Duration TURN_TIME = Duration.ofSeconds(10);
    static final Duration DISCUSS_TIME = Duration.ofSeconds(60);
    static final Duration VOTE_TIME = Duration.ofSeconds(20);
    static final Duration GUESS_TIME = Duration.ofSeconds(20);
    /** 스파이 제거 안내를 읽을 시간 */
    static final Duration PAUSE_TIME = Duration.ofSeconds(3);

    /** 게임 규칙이 아니라 서버 보호용: 메시지 하나의 최대 길이, 1초에 보낼 수 있는 메시지 수 */
    static final int MAX_CHAT_LENGTH = 200;
    static final int MAX_CHATS_PER_SECOND = 5;

    private final GameRoomRepository roomRepository;
    private final GameParticipantRepository participantRepository;
    private final LiarRoomConfigRepository configRepository;
    private final LiarWordRepository wordRepository;
    private final UserActivityService userActivityService;
    private final LiarRecordService recordService;
    private final SimpMessageSendingOperations messaging;
    private final ThreadPoolTaskScheduler taskScheduler;   // 이름이 빈 이름(SchedulerConfig.taskScheduler)과 같아야 주입된다 (웹소켓 내부용 스케줄러 빈이 더 있음)
    private final TransactionTemplate transactionTemplate;
    private final Random random;

    private final Map<Long, LiarGameState> games = new ConcurrentHashMap<>();
    private final Map<Long, ScheduledFuture<?>> timers = new ConcurrentHashMap<>();
    /** 유저ID -> [초 단위 시각, 그 1초 동안 보낸 수] */
    private final Map<Long, long[]> chatRate = new ConcurrentHashMap<>();

    public LiarGameService(GameRoomRepository roomRepository, GameParticipantRepository participantRepository,
                           LiarRoomConfigRepository configRepository, LiarWordRepository wordRepository,
                           UserActivityService userActivityService, LiarRecordService recordService,
                           SimpMessageSendingOperations messaging,
                           ThreadPoolTaskScheduler taskScheduler, PlatformTransactionManager transactionManager,
                           Random liarRandom) {
        this.roomRepository = roomRepository;
        this.participantRepository = participantRepository;
        this.configRepository = configRepository;
        this.wordRepository = wordRepository;
        this.userActivityService = userActivityService;
        this.recordService = recordService;
        this.messaging = messaging;
        this.taskScheduler = taskScheduler;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.random = liarRandom;
    }

    // =========================================================
    // 시작
    // =========================================================

    @Transactional
    public void start(Long roomId, Long userId) {
        GameRoom room = findRoom(roomId);
        if (room.getRoomType() != RoomType.liar) {
            throw new IllegalArgumentException("라이어 게임 방이 아닙니다.");
        }
        GameParticipant requester = room.getParticipants().stream()
                .filter(p -> p.getUser().getId().equals(userId))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("해당 방의 참가자가 아닙니다."));
        if (!requester.isHost()) {
            throw new IllegalStateException("방장만 게임을 시작할 수 있습니다.");
        }
        if (room.getRoomStatus() != RoomStatus.WAITING) {
            throw new IllegalStateException("이미 게임이 진행 중입니다.");
        }

        List<GameParticipant> players = List.copyOf(room.getParticipants());
        LiarRoomConfig config = configRepository.findById(roomId)
                .orElseThrow(() -> new IllegalStateException("라이어 방 설정이 없습니다."));
        LiarMode mode = config.getMode();
        room.getRoomType().validateStartPlayers(players.size());
        mode.validatePlayers(players.size());

        LiarGameState state = deal(roomId, mode, config.getCategory(), players);
        if (games.putIfAbsent(roomId, state) != null) {   // 시작 버튼 연타
            throw new IllegalStateException("이미 게임이 진행 중입니다.");
        }

        room.updateStatus(RoomStatus.PLAYING);
        userActivityService.startPlaying(players.stream().map(p -> p.getUser().getId()).toList());

        synchronized (state) {
            sendCards(state);
            chat(roomId, LiarChatMessage.system("🎭 " + mode.getDisplayName() + " 모드 게임 시작! 카테고리는 [" + state.getCategory() + "] 입니다."));
            enterPhase(state, LiarPhase.CARD, CARD_TIME);
            schedule(state, CARD_TIME, this::startExplainRound);
        }
    }

    /**
     * 제시어 뽑기 + 역할 배정. 방장이 카테고리를 정했으면(fixedCategory) 그 안에서, 아니면 카테고리부터 무작위로 뽑는다.
     */
    private LiarGameState deal(Long roomId, LiarMode mode, String fixedCategory, List<GameParticipant> players) {
        String category = fixedCategory != null ? fixedCategory : randomCategory();
        List<LiarWord> words = new ArrayList<>(wordRepository.findByCategory(category));
        if (words.size() < (mode.needsFoolWord() ? 2 : 1)) {
            throw new IllegalStateException("[" + category + "] 카테고리에 제시어가 부족합니다.");
        }
        Collections.shuffle(words, random);
        String word = words.get(0).getWord();
        String foolWord = mode.needsFoolWord() ? words.get(1).getWord() : null;

        List<LiarRole> roles = mode.roles(players.size());
        Collections.shuffle(roles, random);
        Map<Long, LiarRole> roleByParticipant = new LinkedHashMap<>();
        for (int i = 0; i < players.size(); i++) {
            roleByParticipant.put(players.get(i).getId(), roles.get(i));
        }

        LiarGameState state = new LiarGameState(roomId, mode, category, word, foolWord, roleByParticipant);
        players.forEach(p -> state.addPlayer(p.getId(), p.getUser().getId(), p.getUser().getNickname()));
        return state;
    }

    private String randomCategory() {
        List<String> categories = wordRepository.findCategories();
        if (categories.isEmpty()) {
            throw new IllegalStateException("등록된 제시어가 없습니다.");
        }
        return categories.get(random.nextInt(categories.size()));
    }

    /** 각자의 카드는 개인 큐로만 보낸다 (방 채널에는 역할·제시어를 절대 싣지 않는다) */
    private void sendCards(LiarGameState state) {
        state.getRoles().forEach((participantId, role) -> messaging.convertAndSendToUser(
                String.valueOf(state.userOf(participantId)), "/queue/liar-card", cardOf(state, participantId)));
    }

    private LiarCard cardOf(LiarGameState state, Long participantId) {
        return state.getMode().cardFor(state.roleOf(participantId), state.getCategory(), state.getWord(), state.getFoolWord());
    }

    // =========================================================
    // 설명 -> 토론 -> 투표
    // =========================================================

    private void startExplainRound(LiarGameState state) {
        state.startExplainRound(random);
        state.enter(LiarPhase.EXPLAIN, 0);
        if (state.getRound() > 1) {
            chat(state.getRoomId(), LiarChatMessage.system("🔁 " + state.getRound() + "번째 설명을 시작합니다. 순서를 다시 섞었어요."));
        }
        nextTurn(state);
    }

    /** 지금 차례를 끝내고 다음 사람으로. 아무 말도 안 했으면 표시해 준다 */
    private void nextTurn(LiarGameState state) {
        Long previous = state.currentSpeaker();
        if (previous != null && !state.isSpokeThisTurn() && state.isActive(previous)) {
            chat(state.getRoomId(), new LiarChatMessage("SPEECH", previous, state.nicknameOf(previous), "(말하지 않음)"));
        }

        if (!state.advanceTurn()) {
            enterPhase(state, LiarPhase.DISCUSS, DISCUSS_TIME);
            schedule(state, DISCUSS_TIME, this::startVote);
            return;
        }
        enterPhase(state, LiarPhase.EXPLAIN, TURN_TIME);
        schedule(state, TURN_TIME, this::nextTurn);
    }

    private void startVote(LiarGameState state) {
        enterPhase(state, LiarPhase.VOTE, VOTE_TIME);
        schedule(state, VOTE_TIME, this::closeVote);
    }

    @Transactional
    public void vote(Long roomId, Long userId, Long targetParticipantId) {
        LiarGameState state = requireGame(roomId);
        synchronized (state) {
            Long voter = participantOf(state, userId);
            state.vote(voter, targetParticipantId);
            sendToRoom(roomId, Map.of("type", "VOTE_COUNT",
                    "voted", state.getVotes().size(), "total", state.activeParticipants().size()));
            if (state.allVoted()) {   // 전원 투표하면 시간을 기다리지 않고 마감
                closeVote(state);
            }
        }
    }

    private void closeVote(LiarGameState state) {
        Long accused = state.tally();
        LiarRole accusedRole = accused == null ? null : state.roleOf(accused);
        LiarVoteOutcome outcome = state.getMode().judge(accusedRole);
        String accusedName = accused == null ? null : state.nicknameOf(accused);

        switch (outcome) {
            case LIAR_TEAM_WINS -> endGame(state, accused == null ? LiarEndReason.TIE : LiarEndReason.CITIZEN_ACCUSED, accused == null
                    ? "표가 갈려 아무도 지목되지 않았어요."
                    : accusedName + "님은 라이어가 아니었어요!");
            case LIAR_GUESS -> startGuess(state, accused);
            case SPY_ELIMINATED -> eliminateSpy(state, accused);
        }
    }

    private void startGuess(LiarGameState state, Long liar) {
        state.accuse(liar);
        String who = state.getMode() == LiarMode.FOOL ? "바보" : "라이어";
        chat(state.getRoomId(), LiarChatMessage.system(
                "🎯 " + state.nicknameOf(liar) + "님이 " + who + "였습니다! 마지막 기회: 제시어를 맞히면 라이어 편이 이겨요."));
        messaging.convertAndSendToUser(String.valueOf(state.userOf(liar)), "/queue/liar-notice",
                Map.of("type", "GUESS_CHANCE", "message", "당신이 " + who + "였습니다! 시민들의 제시어를 맞혀 보세요."));
        enterPhase(state, LiarPhase.GUESS, GUESS_TIME);
        schedule(state, GUESS_TIME, s -> endGame(s, LiarEndReason.GUESS_TIMEOUT, "라이어가 시간 안에 제시어를 맞히지 못했어요."));
    }

    @Transactional
    public void guess(Long roomId, Long userId, String guess) {
        LiarGameState state = requireGame(roomId);
        synchronized (state) {
            Long participantId = participantOf(state, userId);
            if (state.getPhase() != LiarPhase.GUESS || !participantId.equals(state.getAccused())) {
                throw new IllegalStateException("지금은 제시어를 맞힐 수 없습니다.");
            }
            String name = state.nicknameOf(participantId);
            chat(roomId, LiarChatMessage.system("🗣 " + name + "님의 추측: " + guess));
            if (state.isCorrectGuess(guess)) {
                endGame(state, LiarEndReason.LIAR_GUESSED, name + "님이 제시어를 맞혔어요!");
            } else {
                endGame(state, LiarEndReason.LIAR_GUESS_WRONG, name + "님이 제시어를 맞히지 못했어요.");
            }
        }
    }

    /** 스파이가 지목됨: 공개 후 제거하고 한 바퀴 더 */
    private void eliminateSpy(LiarGameState state, Long spy) {
        state.eliminate(spy);
        chat(state.getRoomId(), LiarChatMessage.system(
                "🕵 " + state.nicknameOf(spy) + "님은 스파이였습니다! 스파이는 제거되고 한 바퀴 더 진행합니다."));
        if (endIfTooFew(state)) {
            return;
        }
        state.nextRound();
        schedule(state, PAUSE_TIME, this::startExplainRound);
    }

    // =========================================================
    // 채팅
    // =========================================================

    /**
     * 방 채팅. 게임 중에는 단계 규칙(설명 중에는 차례인 사람만)을 서버에서 검사한다 — 화면에서 입력창만 막으면 우회된다.
     * 거절된 메시지는 방송하지 않고 보낸 사람에게만 안내한다.
     */
    public void sendChat(Long roomId, Long userId, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        String message = text.length() > MAX_CHAT_LENGTH ? text.substring(0, MAX_CHAT_LENGTH) : text;
        if (!allowRate(userId)) {
            notice(userId, "메시지를 너무 빨리 보내고 있어요.");
            return;
        }

        LiarGameState state = games.get(roomId);
        if (state == null) {   // 대기 중: 방 참가자면 자유 채팅
            // 웹소켓 처리 중에는 열린 DB 세션이 없어 닉네임을 지연 로딩할 수 없다 -> 유저까지 한 번에 조회
            GameParticipant participant = participantRepository.findByGameRoomIdAndUserIdWithUserAndRoom(roomId, userId)
                    .orElseThrow(() -> new IllegalStateException("해당 방의 참가자가 아닙니다."));
            chat(roomId, new LiarChatMessage("CHAT", participant.getId(), participant.getUser().getNickname(), message));
            return;
        }

        synchronized (state) {
            Long participantId = state.participantOf(userId)
                    .orElseThrow(() -> new IllegalStateException("해당 방의 참가자가 아닙니다."));
            if (!state.canChat(participantId)) {
                notice(userId, state.getPhase() == LiarPhase.EXPLAIN ? "지금은 다른 사람의 설명 차례예요." : "지금은 채팅할 수 없어요.");
                return;
            }
            boolean speech = state.getPhase() == LiarPhase.EXPLAIN;
            if (speech) {
                state.markSpoke();   // 차례 안에서는 여러 번 보낼 수 있다
            }
            chat(roomId, new LiarChatMessage(speech ? "SPEECH" : "CHAT", participantId, state.nicknameOf(participantId), message));
        }
    }

    private boolean allowRate(Long userId) {
        long second = System.currentTimeMillis() / 1000;
        long[] window = chatRate.compute(userId, (id, w) -> (w == null || w[0] != second) ? new long[]{second, 1} : new long[]{second, w[1] + 1});
        return window[1] <= MAX_CHATS_PER_SECOND;
    }

    // =========================================================
    // 탈주
    // =========================================================

    /**
     * 게임 도중 나감 (공통 RoomService 가 참가자를 탈주로 표시한 뒤 LiarRoomEventListener 가 호출).
     * - 라이어가 나감 -> 시민 승리
     * - 남은 사람이 3명 미만 -> 라이어 편 승리
     * - 설명 차례인 사람이 나감 -> 바로 다음 사람
     * - 투표 중 남은 사람이 모두 투표함 -> 마감
     * 스파이·시민이 나가면 그 사람만 빠지고 게임은 계속된다.
     */
    public void handleParticipantLeft(Long roomId, Long userId) {
        LiarGameState state = games.get(roomId);
        if (state == null) {
            return;
        }
        synchronized (state) {
            Optional<Long> found = state.participantOf(userId);
            if (found.isEmpty() || !state.isActive(found.get()) || state.getPhase() == LiarPhase.END) {
                return;
            }
            Long participantId = found.get();
            boolean wasSpeaker = participantId.equals(state.currentSpeaker());
            state.markLeft(participantId);

            if (state.roleOf(participantId) == LiarRole.LIAR) {
                endGame(state, LiarEndReason.LIAR_LEFT, state.nicknameOf(participantId) + "님(라이어)이 게임을 나갔어요.");
                return;
            }
            if (endIfTooFew(state)) {
                return;
            }
            if (wasSpeaker) {
                nextTurn(state);
            } else if (state.getPhase() == LiarPhase.VOTE && state.allVoted()) {
                closeVote(state);
            }
        }
    }

    private boolean endIfTooFew(LiarGameState state) {
        if (state.activeParticipants().size() < RoomType.liar.getMinPlayers()) {
            endGame(state, LiarEndReason.TOO_FEW_PLAYERS, "남은 인원이 부족해 라이어 편이 이겼어요.");
            return true;
        }
        return false;
    }

    // =========================================================
    // 종료
    // =========================================================

    /**
     * 게임 종료: 공개 방송 + 방을 바로 대기 상태로 (마피아처럼 END 에 머물지 않으므로 인원이 줄어도 방이 막히지 않는다)
     * + 탈주자 행 정리 + 참가자 상태 '방 안'으로.
     */
    private void endGame(LiarGameState state, LiarEndReason endReason, String reason) {
        if (state.getPhase() == LiarPhase.END) {
            return;
        }
        state.enter(LiarPhase.END, 0);
        state.nextTimerVersion();   // 남은 타이머 무효화
        cancelTimer(state.getRoomId());
        games.remove(state.getRoomId(), state);

        Long roomId = state.getRoomId();
        recordService.recordGameEnd(state, endReason);   // 탈주자 행을 지우기 전에 기록
        returnRoomToWaiting(roomId);

        Long liar = state.findByRole(LiarRole.LIAR);
        Long spy = state.findByRole(LiarRole.SPY);
        sendToRoom(roomId, new LiarGameEndMessage("GAME_END", endReason.winner().name(), reason, state.getMode(),
                state.getCategory(), state.getWord(), state.getFoolWord(),
                state.nicknameOf(liar), spy == null ? null : state.nicknameOf(spy)));
        chat(roomId, LiarChatMessage.system((endReason.winner() == LiarTeam.LIAR ? "😈 라이어 편 승리! " : "🎉 시민 승리! ") + reason));
    }

    /** 방을 대기 상태로 + 탈주자 행 정리(orphanRemoval) + 남은 사람 상태 '방 안' */
    private void returnRoomToWaiting(Long roomId) {
        roomRepository.findById(roomId).ifPresent(room -> {
            room.updateStatus(RoomStatus.WAITING);
            room.getParticipants().removeIf(GameParticipant::isLeftGame);
            userActivityService.backToRoom(room.getParticipants().stream().map(p -> p.getUser().getId()).toList(), roomId);
        });
    }

    /** 방이 삭제됨(전원 퇴장): 메모리 상태와 타이머 정리 */
    public void closeGame(Long roomId) {
        LiarGameState state = games.remove(roomId);
        if (state != null) {
            synchronized (state) {
                state.enter(LiarPhase.END, 0);
                state.nextTimerVersion();
            }
        }
        cancelTimer(roomId);
    }

    // =========================================================
    // 타이머·방송
    // =========================================================

    private void enterPhase(LiarGameState state, LiarPhase phase, Duration duration) {
        long now = System.currentTimeMillis();
        long endsAt = now + duration.toMillis();
        state.enter(phase, endsAt);
        Long speaker = state.currentSpeaker();
        List<LiarPhaseMessage.Speaker> order = phase == LiarPhase.EXPLAIN
                ? state.getSpeakOrder().stream().map(id -> new LiarPhaseMessage.Speaker(id, state.nicknameOf(id))).toList()
                : List.of();
        sendToRoom(state.getRoomId(), LiarPhaseMessage.of(phase, state.getRound(), endsAt, now,
                speaker, speaker == null ? null : state.nicknameOf(speaker), order));
    }

    private void schedule(LiarGameState state, Duration delay, Consumer<LiarGameState> step) {
        long version = state.nextTimerVersion();
        Long roomId = state.getRoomId();
        ScheduledFuture<?> future = taskScheduler.schedule(() -> fire(roomId, version, step), Instant.now().plus(delay));
        ScheduledFuture<?> previous = timers.put(roomId, future);
        if (previous != null) {
            previous.cancel(false);
        }
    }

    private void fire(Long roomId, long version, Consumer<LiarGameState> step) {
        LiarGameState state = games.get(roomId);
        if (state == null) {
            return;
        }
        synchronized (state) {
            if (state.getTimerVersion() != version || state.getPhase() == LiarPhase.END) {
                return;   // 그 사이 단계가 바뀜 (전원 투표로 조기 마감 등)
            }
            try {
                transactionTemplate.executeWithoutResult(status -> step.accept(state));
            } catch (Exception e) {
                log.error("라이어 방 [{}] 단계 진행 실패 - 게임을 종료하고 대기 상태로 되돌립니다.", roomId, e);
                abort(state);
            }
        }
    }

    /** 진행 중 오류: 게임을 멈춘 채 두지 않고 대기 상태로 되돌린다 */
    private void abort(LiarGameState state) {
        Long roomId = state.getRoomId();
        closeGame(roomId);
        try {
            transactionTemplate.executeWithoutResult(status -> returnRoomToWaiting(roomId));
        } catch (Exception e) {
            log.error("라이어 방 [{}] 대기 상태 복구도 실패", roomId, e);
        }
        sendToRoom(roomId, Map.of("type", "GAME_ABORTED", "message", "오류로 게임이 중단되었어요. 다시 시작해 주세요."));
        chat(roomId, LiarChatMessage.system("⚠ 오류로 게임이 중단되었어요. 다시 시작해 주세요."));
    }

    private void cancelTimer(Long roomId) {
        ScheduledFuture<?> future = timers.remove(roomId);
        if (future != null) {
            future.cancel(false);
        }
    }

    private void sendToRoom(Long roomId, Object payload) {
        messaging.convertAndSend("/sub/room/" + roomId + "/liar", payload);
    }

    private void chat(Long roomId, LiarChatMessage message) {
        messaging.convertAndSend("/sub/room/" + roomId + "/chat", message);
    }

    private void notice(Long userId, String message) {
        messaging.convertAndSendToUser(String.valueOf(userId), "/queue/liar-notice", Map.of("type", "NOTICE", "message", message));
    }

    private LiarGameState requireGame(Long roomId) {
        LiarGameState state = games.get(roomId);
        if (state == null) {
            throw new IllegalStateException("진행 중인 게임이 없습니다.");
        }
        return state;
    }

    private Long participantOf(LiarGameState state, Long userId) {
        return state.participantOf(userId)
                .orElseThrow(() -> new IllegalStateException("이 게임의 참가자가 아닙니다."));
    }

    private GameRoom findRoom(Long roomId) {
        return roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 방입니다. ID: " + roomId));
    }

    /**
     * 내 시점의 현재 상태 (입장·새로고침 시 화면 복원). 진행 중이 아니면 playing = false.
     */
    public LiarGameView view(Long roomId, Long userId) {
        LiarGameState state = games.get(roomId);
        if (state == null) {
            return LiarGameView.notPlaying();
        }
        synchronized (state) {
            Long me = participantOf(state, userId);
            List<Long> removed = new ArrayList<>(state.getLeft());
            removed.addAll(state.getEliminated());
            List<LiarPhaseMessage.Speaker> order = state.getSpeakOrder().stream()
                    .map(id -> new LiarPhaseMessage.Speaker(id, state.nicknameOf(id))).toList();
            return new LiarGameView(true, state.getMode(), state.getPhase(), state.getRound(),
                    state.getPhaseEndsAt(), System.currentTimeMillis(), state.currentSpeaker(), order,
                    me, cardOf(state, me), removed,
                    state.getPhase() == LiarPhase.GUESS && me.equals(state.getAccused()),
                    state.getVotes().get(me));
        }
    }

    /** 테스트용: 진행 중인 게임 상태 */
    LiarGameState gameState(Long roomId) {
        return games.get(roomId);
    }
}
