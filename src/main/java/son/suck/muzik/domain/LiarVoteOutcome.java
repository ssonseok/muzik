package son.suck.muzik.domain;

/** 투표로 지목된 결과에 따라 게임이 어떻게 이어지는지 */
public enum LiarVoteOutcome {
    /** 시민이 지목됐거나 동률 -> 라이어 편 승리 */
    LIAR_TEAM_WINS,
    /** 라이어가 지목됨 -> 라이어가 제시어를 맞힐 마지막 기회 */
    LIAR_GUESS,
    /** 스파이가 지목됨 -> 스파이 제거 후 설명·토론·투표를 한 바퀴 더 */
    SPY_ELIMINATED
}
