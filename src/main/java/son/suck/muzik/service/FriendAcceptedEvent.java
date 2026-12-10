package son.suck.muzik.service;

/** 친구 수락 완료. 커밋된 뒤 두 사람의 친구 목록 화면을 갱신한다 (FriendStatusNotifier) */
public record FriendAcceptedEvent(Long userId, Long otherUserId) {
}
