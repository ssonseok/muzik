package son.suck.muzik.service;

import son.suck.muzik.domain.RoomType;

/**
 * 방 구성이 바뀌었음을 알리는 이벤트 (RoomService 가 발행).
 * 게임별 리스너가 받아서 필요한 화면 갱신(로비 목록, 방 참가자 목록 등)을 방송한다.
 * -> 방송 코드가 컨트롤러·스케줄러 여러 곳에 흩어지지 않고, 새 게임은 리스너만 추가하면 된다.
 *
 * @param userId         퇴장한 사용자 (LEFT 일 때만, 그 외 null)
 * @param nickname       퇴장한 사용자 닉네임 (LEFT 일 때만, 퇴장 안내 메시지용)
 * @param leftDuringGame 진행 중인 게임에서 나감(탈주) - 게임별 리스너가 즉시 승패 판정·탈주 안내
 */
public record RoomChangedEvent(Long roomId, RoomType roomType, Change change, boolean roomDeleted,
                               Long userId, String nickname, boolean leftDuringGame) {

    public enum Change {
        CREATED,
        JOINED,
        LEFT
    }

    public RoomChangedEvent(Long roomId, RoomType roomType, Change change, boolean roomDeleted) {
        this(roomId, roomType, change, roomDeleted, null, null, false);
    }
}
