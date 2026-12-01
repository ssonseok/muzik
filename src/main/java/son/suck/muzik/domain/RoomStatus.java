package son.suck.muzik.domain;

/**
 * 방 상태. 기존 문자열("WAITING" 등)과 같은 이름으로 DB에 저장되므로 기존 데이터와 호환된다.
 */
public enum RoomStatus {
    WAITING,  // 대기 중 (입장 가능, 로비 목록에 노출)
    PLAYING,  // 게임 중
    END       // 게임 종료 (마피아: 다시하기 전까지)
}
