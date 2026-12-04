package son.suck.muzik.domain;

/**
 * 라이어 게임 역할. 바보 모드의 바보도 내부적으로는 LIAR 다 (본인에게는 시민과 똑같이 보인다).
 */
public enum LiarRole {
    CITIZEN,
    LIAR,
    SPY;

    /** 라이어 편 (라이어 + 스파이) */
    public boolean isLiarTeam() {
        return this != CITIZEN;
    }
}
