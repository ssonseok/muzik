package son.suck.muzik.domain;

/** 라이어 게임 진행 단계 (진행 상태는 메모리에만 있다) */
public enum LiarPhase {
    /** 각자 카드 확인 */
    CARD,
    /** 무작위 순서로 한 명씩 설명 (차례인 사람만 채팅) */
    EXPLAIN,
    /** 자유 토론 */
    DISCUSS,
    /** 라이어 지목 투표 */
    VOTE,
    /** 지목된 라이어의 제시어 추측 */
    GUESS,
    END
}
