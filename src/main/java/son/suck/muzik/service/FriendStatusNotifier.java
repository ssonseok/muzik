package son.suck.muzik.service;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import son.suck.muzik.domain.UserOnlineStatus;
import son.suck.muzik.dto.FriendUpdateDto;
import son.suck.muzik.repository.UserFriendRepository;
import son.suck.muzik.repository.UserStatusRepository;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 친구 상태가 바뀔 때만 친구들에게 알려 준다 (기존: 모든 화면이 3초마다 친구 목록을 재조회 -> docs/load-test.md)
 *
 * - 웹소켓 연결·끊김, 커밋된 활동 상태 변경(방 입장/게임 시작 등)이 들어오면 그 시점의 최종 상태를 다시 계산하고,
 *   마지막으로 알린 상태와 다를 때만 "접속 중인 친구"에게 보낸다. 페이지를 옮겨 다녀도 알림이 나가지 않는다.
 * - 일꾼 스레드가 하나라서 같은 사용자의 알림 순서가 뒤바뀌지 않고, 대기 중인 같은 사용자의 요청은 하나로 합쳐진다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FriendStatusNotifier {

    private static final String DESTINATION = "/queue/friends";
    /** 접속 유예 시간이 확실히 지난 뒤 확인하기 위한 여유 */
    private static final long GRACE_MARGIN_MS = 200;

    private final PresenceService presenceService;
    private final UserStatusRepository userStatusRepository;
    private final UserFriendRepository userFriendRepository;
    private final SimpMessagingTemplate messagingTemplate;

    /** userId -> 마지막으로 알린 상태 (없으면 OFFLINE) */
    private final Map<Long, UserOnlineStatus> lastSent = new ConcurrentHashMap<>();
    private final Set<Long> waiting = ConcurrentHashMap.newKeySet();
    private final ScheduledThreadPoolExecutor worker = createWorker();

    private static ScheduledThreadPoolExecutor createWorker() {
        return new ScheduledThreadPoolExecutor(1, task -> {
            Thread thread = new Thread(task, "friend-status");
            thread.setDaemon(true);
            return thread;
        }, new ThreadPoolExecutor.DiscardPolicy());   // 서버 종료 중에 들어온 알림은 버린다
    }

    /** 상태가 바뀌었을 수 있음 -> 확인 예약 */
    public void statusChanged(Long userId) {
        if (waiting.add(userId)) {
            worker.execute(() -> {
                waiting.remove(userId);   // 먼저 지워야 확인 도중에 온 변경을 놓치지 않는다
                notifyIfChanged(userId);
            });
        }
    }

    /** 웹소켓이 끊김 -> 유예 시간이 지난 뒤에 확인 (그 사이 다시 접속하면 변화 없음) */
    public void disconnected(Long userId) {
        worker.schedule(() -> statusChanged(userId),
                PresenceService.DEFAULT_GRACE.toMillis() + GRACE_MARGIN_MS, TimeUnit.MILLISECONDS);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onActivityChanged(UserActivityChangedEvent event) {
        event.userIds().forEach(this::statusChanged);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onFriendAccepted(FriendAcceptedEvent event) {
        send(event.userId(), FriendUpdateDto.listChanged());
        send(event.otherUserId(), FriendUpdateDto.listChanged());
    }

    void notifyIfChanged(Long userId) {
        try {
            UserOnlineStatus status = presenceService.resolveStatus(
                    userId, userStatusRepository.findById(userId).orElse(null));
            if (status == lastSent.getOrDefault(userId, UserOnlineStatus.OFFLINE)) {
                return;
            }
            if (status == UserOnlineStatus.OFFLINE) {
                lastSent.remove(userId);
            } else {
                lastSent.put(userId, status);
            }

            FriendUpdateDto update = FriendUpdateDto.status(userId, status);
            userFriendRepository.findUserIdsHavingFriend(userId).stream()
                    .filter(presenceService::isOnline)
                    .forEach(friendId -> send(friendId, update));
        } catch (RuntimeException e) {
            log.warn("친구 상태 알림 실패 - userId: {}", userId, e);
        }
    }

    private void send(Long userId, FriendUpdateDto update) {
        messagingTemplate.convertAndSendToUser(String.valueOf(userId), DESTINATION, update);
    }

    @PreDestroy
    void shutdown() {
        worker.shutdownNow();
    }
}
