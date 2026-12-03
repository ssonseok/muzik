package son.suck.muzik.domain;

/** 마피아 게임 사망 원인 (생존자는 null) */
public enum MafiaDeathCause {
    NIGHT_KILL,  // 밤에 마피아에게 살해
    EXECUTION,   // 낮 투표로 처형
    LEFT         // 게임 도중 나감(탈주)
}
