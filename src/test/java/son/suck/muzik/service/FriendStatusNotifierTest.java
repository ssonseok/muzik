package son.suck.muzik.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import son.suck.muzik.domain.UserOnlineStatus;
import son.suck.muzik.dto.FriendUpdateDto;
import son.suck.muzik.repository.UserFriendRepository;
import son.suck.muzik.repository.UserStatusRepository;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

/** 친구 상태 알림: 바뀔 때만, 접속 중인 친구에게만 */
class FriendStatusNotifierTest {

    private static final long ME = 1L;
    private static final String QUEUE = "/queue/friends";

    private PresenceService presence;
    private SimpMessagingTemplate messaging;
    private FriendStatusNotifier notifier;

    @BeforeEach
    void setUp() {
        presence = mock(PresenceService.class);
        messaging = mock(SimpMessagingTemplate.class);
        UserStatusRepository statuses = mock(UserStatusRepository.class);
        UserFriendRepository friends = mock(UserFriendRepository.class);
        given(statuses.findById(ME)).willReturn(Optional.empty());
        given(friends.findUserIdsHavingFriend(ME)).willReturn(List.of(2L, 3L));
        given(presence.isOnline(2L)).willReturn(true);
        given(presence.isOnline(3L)).willReturn(false);
        notifier = new FriendStatusNotifier(presence, statuses, friends, messaging);
    }

    private void myStatus(UserOnlineStatus status) {
        given(presence.resolveStatus(eq(ME), any())).willReturn(status);
    }

    @Test
    @DisplayName("접속하면 접속 중인 친구에게만 알린다")
    void notifiesOnlineFriendsOnly() {
        myStatus(UserOnlineStatus.ONLINE);

        notifier.notifyIfChanged(ME);

        verify(messaging).convertAndSendToUser("2", QUEUE, FriendUpdateDto.status(ME, UserOnlineStatus.ONLINE));
        verifyNoMoreInteractions(messaging);
    }

    @Test
    @DisplayName("상태가 그대로면(페이지 이동으로 재연결 등) 다시 알리지 않는다")
    void skipsWhenUnchanged() {
        myStatus(UserOnlineStatus.ONLINE);

        notifier.notifyIfChanged(ME);
        notifier.notifyIfChanged(ME);

        verify(messaging, times(1)).convertAndSendToUser(any(), any(), any(Object.class));
    }

    @Test
    @DisplayName("게임 시작 -> 오프라인 -> 재접속을 순서대로 알린다")
    void notifiesEachChange() {
        for (UserOnlineStatus status : List.of(UserOnlineStatus.ONLINE, UserOnlineStatus.PLAYING,
                UserOnlineStatus.OFFLINE, UserOnlineStatus.ONLINE)) {
            myStatus(status);
            notifier.notifyIfChanged(ME);
        }

        verify(messaging, times(2)).convertAndSendToUser("2", QUEUE, FriendUpdateDto.status(ME, UserOnlineStatus.ONLINE));
        verify(messaging).convertAndSendToUser("2", QUEUE, FriendUpdateDto.status(ME, UserOnlineStatus.PLAYING));
        verify(messaging).convertAndSendToUser("2", QUEUE, FriendUpdateDto.status(ME, UserOnlineStatus.OFFLINE));
    }

    @Test
    @DisplayName("친구 수락 시 두 사람 모두 목록 갱신 알림을 받는다")
    void friendAccepted() {
        notifier.onFriendAccepted(new FriendAcceptedEvent(ME, 2L));

        verify(messaging).convertAndSendToUser("1", QUEUE, FriendUpdateDto.listChanged());
        verify(messaging).convertAndSendToUser("2", QUEUE, FriendUpdateDto.listChanged());
    }
}
