package son.suck.muzik.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * 라이어 게임 모드 (전략). 모드마다 다른 것은 "역할 구성"과 "각자에게 보여 줄 카드" 두 가지뿐이고,
 * 설명·토론·투표·추측 진행과 승패 판정은 모든 모드가 공통 엔진을 쓴다.
 * 새 모드 = 상수 하나 + 두 메서드 구현.
 *
 * 상수 이름이 DB(liar_room_config.mode, 기록)에 저장되므로 이름은 바꾸지 말 것.
 */
public enum LiarMode {

    /** 라이어 1명. 라이어는 카테고리만 안다 */
    NORMAL("일반", 3) {
        @Override
        public LiarCard cardFor(LiarRole role, String category, String word, String foolWord) {
            return role == LiarRole.LIAR
                    ? new LiarCard(category, null, "당신은 라이어입니다! 제시어를 모르는 걸 들키지 마세요.")
                    : new LiarCard(category, word, null);
        }
    },

    /** 라이어(바보) 1명. 바보는 같은 카테고리의 다른 제시어를 받고, 자기가 라이어인 줄 모른다 */
    FOOL("바보", 3) {
        @Override
        public LiarCard cardFor(LiarRole role, String category, String word, String foolWord) {
            // 바보 카드는 시민 카드와 모양이 같아야 한다 (안내 문구 없음)
            return new LiarCard(category, role == LiarRole.LIAR ? foolWord : word, null);
        }

        @Override
        public boolean needsFoolWord() {
            return true;
        }
    },

    /** 라이어 1명 + 스파이 1명. 스파이는 제시어를 알지만 라이어가 누군지는 모른다 */
    SPY("스파이", 5) {
        @Override
        public LiarCard cardFor(LiarRole role, String category, String word, String foolWord) {
            return switch (role) {
                case LIAR -> new LiarCard(category, null, "당신은 라이어입니다! 제시어를 모르는 걸 들키지 마세요.");
                case SPY -> new LiarCard(category, word,
                        "당신은 스파이입니다! 라이어가 누군지는 모르지만, 라이어 편입니다. 시민이 지목되게 유도하세요.");
                case CITIZEN -> new LiarCard(category, word, null);
            };
        }

        @Override
        public List<LiarRole> roles(int players) {
            List<LiarRole> roles = super.roles(players);
            roles.set(1, LiarRole.SPY);
            return roles;
        }
    };

    private final String displayName;
    private final int minPlayers;

    LiarMode(String displayName, int minPlayers) {
        this.displayName = displayName;
        this.minPlayers = minPlayers;
    }

    /** role 에게 보여 줄 카드. foolWord 는 바보 모드에서만 쓴다 */
    public abstract LiarCard cardFor(LiarRole role, String category, String word, String foolWord);

    /** 인원수만큼의 역할 (섞기 전): 라이어 1명 + 나머지 시민 */
    public List<LiarRole> roles(int players) {
        validatePlayers(players);
        List<LiarRole> roles = new ArrayList<>();
        roles.add(LiarRole.LIAR);
        while (roles.size() < players) {
            roles.add(LiarRole.CITIZEN);
        }
        return roles;
    }

    /** 바보에게 줄 두 번째 제시어가 필요한지 */
    public boolean needsFoolWord() {
        return false;
    }

    /**
     * 투표 결과 판정 (모든 모드 공통).
     *
     * @param accused 최다 득표자의 역할. 동률이면 null
     */
    public LiarVoteOutcome judge(LiarRole accused) {
        if (accused == null || accused == LiarRole.CITIZEN) {
            return LiarVoteOutcome.LIAR_TEAM_WINS;
        }
        return accused == LiarRole.LIAR ? LiarVoteOutcome.LIAR_GUESS : LiarVoteOutcome.SPY_ELIMINATED;
    }

    /** 이 모드에서 나올 수 있는 역할 (내 정보의 역할별 승률 칸) */
    public List<LiarRole> statRoles() {
        return switch (this) {
            case SPY -> List.of(LiarRole.LIAR, LiarRole.SPY, LiarRole.CITIZEN);
            default -> List.of(LiarRole.LIAR, LiarRole.CITIZEN);
        };
    }

    /** 화면에 보여 줄 역할 이름 (바보 모드의 라이어는 "바보") */
    public String roleLabel(LiarRole role) {
        return switch (role) {
            case LIAR -> this == FOOL ? "바보" : "라이어";
            case SPY -> "스파이";
            case CITIZEN -> "시민";
        };
    }

    public void validatePlayers(int players) {
        if (players < minPlayers) {
            throw new IllegalStateException(displayName + " 모드는 최소 " + minPlayers + "명이 필요합니다. (현재 " + players + "명)");
        }
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getMinPlayers() {
        return minPlayers;
    }
}
