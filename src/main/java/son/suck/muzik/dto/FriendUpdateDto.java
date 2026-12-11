package son.suck.muzik.dto;

import son.suck.muzik.domain.UserOnlineStatus;

/**
 * 친구 패널에 보내는 실시간 알림 (/user/queue/friends)
 * - STATUS: 친구 한 명의 상태가 바뀜
 * - LIST_CHANGED: 친구가 새로 생김 -> 화면이 목록을 다시 불러온다
 */
public record FriendUpdateDto(Type type, Long friendUserId, UserOnlineStatus status) {

    public enum Type {STATUS, LIST_CHANGED}

    public static FriendUpdateDto status(Long friendUserId, UserOnlineStatus status) {
        return new FriendUpdateDto(Type.STATUS, friendUserId, status);
    }

    public static FriendUpdateDto listChanged() {
        return new FriendUpdateDto(Type.LIST_CHANGED, null, null);
    }
}
