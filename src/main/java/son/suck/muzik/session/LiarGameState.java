package son.suck.muzik.session;

import lombok.Getter;
import son.suck.muzik.domain.LiarMode;
import son.suck.muzik.domain.LiarPhase;
import son.suck.muzik.domain.LiarRole;

import java.util.*;

/**
 * 진행 중인 라이어 게임 한 판의 상태 (메모리).
 * 스레드 안전하지 않다: LiarGameService 가 방마다 이 객체로 동기화(synchronized)한 상태에서만 접근한다.
 * (설명 채팅·투표 요청·단계 타이머가 동시에 들어오므로)
 */
@Getter
public class LiarGameState {

    private final Long roomId;
    private final LiarMode mode;
    private final String category;
    private final String word;
    /** 바보 모드에서 바보가 받은 단어 (그 외 null) */
    private final String foolWord;

    /** 참가자ID -> 역할 (입장 순서) */
    private final Map<Long, LiarRole> roles;
    private final Map<Long, Long> participantByUser = new HashMap<>();
    private final Map<Long, Long> userByParticipant = new HashMap<>();
    private final Map<Long, String> nicknames = new HashMap<>();

    /** 게임 도중 나간 사람 */
    private final Set<Long> left = new HashSet<>();
    /** 투표로 제거된 스파이 */
    private final Set<Long> eliminated = new HashSet<>();

    private LiarPhase phase = LiarPhase.CARD;
    private int round = 1;
    private long phaseEndsAt;

    private List<Long> speakOrder = List.of();
    private int turnIndex;
    private boolean spokeThisTurn;

    /** 투표자 참가자ID -> 지목한 참가자ID */
    private final Map<Long, Long> votes = new HashMap<>();
    /** 추측 단계의 지목된 라이어 */
    private Long accused;

    /** 예약된 단계 타이머의 버전. 단계가 바뀔 때마다 올려서, 늦게 실행된 옛 타이머는 무시한다 */
    private long timerVersion;

    public LiarGameState(Long roomId, LiarMode mode, String category, String word, String foolWord,
                         Map<Long, LiarRole> roles) {
        this.roomId = roomId;
        this.mode = mode;
        this.category = category;
        this.word = word;
        this.foolWord = foolWord;
        this.roles = new LinkedHashMap<>(roles);
    }

    public void addPlayer(Long participantId, Long userId, String nickname) {
        participantByUser.put(userId, participantId);
        userByParticipant.put(participantId, userId);
        nicknames.put(participantId, nickname);
    }

    // ---- 참가자 ----

    public Optional<Long> participantOf(Long userId) {
        return Optional.ofNullable(participantByUser.get(userId));
    }

    public Long userOf(Long participantId) {
        return userByParticipant.get(participantId);
    }

    public String nicknameOf(Long participantId) {
        return nicknames.get(participantId);
    }

    public LiarRole roleOf(Long participantId) {
        return roles.get(participantId);
    }

    /** 아직 게임에 참여 중 (나가지도, 제거되지도 않음) */
    public boolean isActive(Long participantId) {
        return roles.containsKey(participantId) && !left.contains(participantId) && !eliminated.contains(participantId);
    }

    public List<Long> activeParticipants() {
        return roles.keySet().stream().filter(this::isActive).toList();
    }

    public Long findByRole(LiarRole role) {
        return roles.entrySet().stream()
                .filter(e -> e.getValue() == role)
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(null);
    }

    public void markLeft(Long participantId) {
        left.add(participantId);
        votes.remove(participantId);
    }

    public void eliminate(Long participantId) {
        eliminated.add(participantId);
        votes.remove(participantId);
    }

    // ---- 단계 ----

    public void enter(LiarPhase phase, long endsAt) {
        this.phase = phase;
        this.phaseEndsAt = endsAt;
    }

    /** 설명 라운드 시작: 남아 있는 사람을 무작위 순서로 (먼저 말하는 사람이 불리하므로 매 라운드 섞는다) */
    public void startExplainRound(Random random) {
        List<Long> order = new ArrayList<>(activeParticipants());
        Collections.shuffle(order, random);
        this.speakOrder = List.copyOf(order);
        this.turnIndex = -1;
        this.votes.clear();
        this.accused = null;
    }

    public long nextTimerVersion() {
        return ++timerVersion;
    }

    public void nextRound() {
        round++;
    }

    /**
     * 다음 차례로 (나간 사람은 건너뜀).
     *
     * @return 다음 설명할 사람이 있으면 true, 한 바퀴가 끝났으면 false
     */
    public boolean advanceTurn() {
        spokeThisTurn = false;
        do {
            turnIndex++;
        } while (turnIndex < speakOrder.size() && !isActive(speakOrder.get(turnIndex)));
        return turnIndex < speakOrder.size();
    }

    public Long currentSpeaker() {
        return phase == LiarPhase.EXPLAIN && turnIndex >= 0 && turnIndex < speakOrder.size()
                ? speakOrder.get(turnIndex) : null;
    }

    public void markSpoke() {
        spokeThisTurn = true;
    }

    /** 이 사람이 지금 채팅할 수 있는지 */
    public boolean canChat(Long participantId) {
        if (!isActive(participantId)) {
            return false;
        }
        return switch (phase) {
            case EXPLAIN -> participantId.equals(currentSpeaker());
            case DISCUSS, VOTE -> true;
            case CARD, GUESS -> false;
            case END -> true;
        };
    }

    // ---- 투표 ----

    public void vote(Long voter, Long target) {
        if (phase != LiarPhase.VOTE) {
            throw new IllegalStateException("지금은 투표 시간이 아닙니다.");
        }
        if (!isActive(voter)) {
            throw new IllegalStateException("투표할 수 없는 참가자입니다.");
        }
        if (!isActive(target)) {
            throw new IllegalArgumentException("지목할 수 없는 참가자입니다.");
        }
        if (voter.equals(target)) {
            throw new IllegalArgumentException("자기 자신은 지목할 수 없습니다.");
        }
        votes.put(voter, target);   // 마감 전까지 바꿀 수 있다
    }

    public boolean allVoted() {
        return activeParticipants().stream().allMatch(votes::containsKey);
    }

    /** 남아 있는 사람의 표만 센다. 최다 득표자가 한 명이면 그 사람, 동률·무투표면 null */
    public Long tally() {
        Map<Long, Integer> counts = new HashMap<>();
        votes.forEach((voter, target) -> {
            if (isActive(voter) && isActive(target)) {
                counts.merge(target, 1, Integer::sum);
            }
        });
        if (counts.isEmpty()) {
            return null;
        }
        int max = Collections.max(counts.values());
        List<Long> top = counts.entrySet().stream().filter(e -> e.getValue() == max).map(Map.Entry::getKey).toList();
        return top.size() == 1 ? top.get(0) : null;
    }

    public void accuse(Long participantId) {
        this.accused = participantId;
    }

    /** 제시어 추측 정답 판정: 띄어쓰기·특수문자·대소문자 무시 (바보가 받은 단어는 정답 아님) */
    public boolean isCorrectGuess(String guess) {
        String normalized = normalize(guess);
        return !normalized.isEmpty() && normalized.equals(normalize(word));
    }

    static String normalize(String text) {
        return text == null ? "" : text.replaceAll("[^a-zA-Z0-9가-힣]", "").toLowerCase();
    }
}
