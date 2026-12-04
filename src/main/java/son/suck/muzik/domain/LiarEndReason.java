package son.suck.muzik.domain;

/** 게임이 끝난 이유 (기록·통계용: "라이어가 어떻게 이겼나/졌나") */
public enum LiarEndReason {
    /** 시민이 지목됨 -> 라이어 편 승리 */
    CITIZEN_ACCUSED(LiarTeam.LIAR),
    /** 동률·무투표 -> 라이어 편 승리 */
    TIE(LiarTeam.LIAR),
    /** 지목된 라이어가 제시어를 맞힘 -> 라이어 편 승리 */
    LIAR_GUESSED(LiarTeam.LIAR),
    /** 지목된 라이어가 틀림 -> 시민 승리 */
    LIAR_GUESS_WRONG(LiarTeam.CITIZEN),
    /** 지목된 라이어가 시간 안에 못 맞힘 -> 시민 승리 */
    GUESS_TIMEOUT(LiarTeam.CITIZEN),
    /** 라이어가 게임 도중 나감 -> 시민 승리 */
    LIAR_LEFT(LiarTeam.CITIZEN),
    /** 남은 인원 부족 -> 라이어 편 승리 */
    TOO_FEW_PLAYERS(LiarTeam.LIAR);

    private final LiarTeam winner;

    LiarEndReason(LiarTeam winner) {
        this.winner = winner;
    }

    public LiarTeam winner() {
        return winner;
    }
}
