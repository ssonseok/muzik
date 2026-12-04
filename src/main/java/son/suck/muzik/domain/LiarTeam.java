package son.suck.muzik.domain;

/** 라이어 게임 편. 스파이는 라이어 편이다 */
public enum LiarTeam {
    LIAR,
    CITIZEN;

    public static LiarTeam of(LiarRole role) {
        return role.isLiarTeam() ? LIAR : CITIZEN;
    }
}
