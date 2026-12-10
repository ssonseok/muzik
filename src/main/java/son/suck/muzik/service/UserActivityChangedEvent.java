package son.suck.muzik.service;

import java.util.List;

/** 활동 상태(방 입장/게임 중)가 바뀐 사용자들. 커밋된 뒤 친구들에게 알린다 (FriendStatusNotifier) */
public record UserActivityChangedEvent(List<Long> userIds) {
}
