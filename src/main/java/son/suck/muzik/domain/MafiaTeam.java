package son.suck.muzik.domain;

/** 마피아 게임의 팀. 마피아를 제외한 모든 직업은 시민팀이다. */
public enum MafiaTeam {
    MAFIA,
    CITIZEN;

    public static MafiaTeam of(Mafia_Role role) {
        return role == Mafia_Role.MAFIA ? MAFIA : CITIZEN;
    }
}
