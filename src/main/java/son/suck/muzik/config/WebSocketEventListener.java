package son.suck.muzik.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import son.suck.muzik.service.FriendStatusNotifier;
import son.suck.muzik.service.PresenceService;
import son.suck.muzik.service.RoomLeaveScheduler;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 웹소켓 연결/끊김 이벤트의 단일 처리 지점
 * (기존에는 GameWebSocketController 에도 끊김 처리기가 있어 leaveRoom 이 두 번 호출됐음)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebSocketEventListener {

    private static final Pattern ROOM_CHANNEL = Pattern.compile("^/sub/room/(\\d+)/.+$");

    private final PresenceService presenceService;
    private final RoomLeaveScheduler roomLeaveScheduler;
    private final FriendStatusNotifier friendStatusNotifier;

    /**
     * 웹소켓 연결 -> 접속 세션 등록 (메모리)
     * 기존: DB 상태를 ONLINE 으로 덮어써서, 방 입장(IN_ROOM) 직후 게임 화면 소켓이 연결되면
     *       IN_ROOM 이 ONLINE 으로 지워졌음 -> 이제 DB 활동 상태는 건드리지 않는다.
     */
    @EventListener
    public void handleWebSocketConnectListener(SessionConnectEvent event) {
        StompHeaderAccessor headerAccessor = StompHeaderAccessor.wrap(event.getMessage());
        Map<String, Object> attributes = headerAccessor.getSessionAttributes();
        Long userId = (attributes == null) ? null : (Long) attributes.get("userId");

        if (userId != null) {
            presenceService.connected(userId, headerAccessor.getSessionId());
            friendStatusNotifier.statusChanged(userId);
        }
    }

    /**
     * 웹소켓 끊김
     * 1) 접속 세션 해제 (PresenceService, 유예 시간 후 오프라인)
     * 2) 노래퀴즈 방에 있던 세션이면 유예 시간 뒤 자동 퇴장 예약 (새로고침 시 재입장하면 취소)
     *
     * 기존: @Transactional 안에서 leaveRoom 예외를 catch -> rollback-only 로 다른 변경까지 롤백되던 문제
     *       -> 이 리스너는 트랜잭션을 열지 않고, 퇴장은 서비스 자체 트랜잭션에서 처리
     */
    @EventListener
    public void handleWebSocketDisconnectListener(SessionDisconnectEvent event) {
        presenceService.disconnected(event.getSessionId());

        Map<String, Object> attributes = StompHeaderAccessor.wrap(event.getMessage()).getSessionAttributes();
        if (attributes == null) {
            return;
        }

        Long roomId = (Long) attributes.get("roomId");
        Long userId = (Long) attributes.get("userId");

        if (userId != null) {
            friendStatusNotifier.disconnected(userId);
        }
        if (roomId != null && userId != null) {
            roomLeaveScheduler.scheduleLeave(roomId, userId);
        }
    }

    /**
     * 마피아 방 채널(/sub/room/{roomId}/...) 구독 = 이 연결이 그 방 화면이라는 뜻
     * - 세션에 roomId 기록 -> 끊기면 자동 퇴장 예약 (기존: 마피아는 끊김 처리가 없어 유령 참가자 발생)
     * - 새로고침으로 다시 구독하면 예약된 퇴장 취소
     * 구독 권한(참가자만)은 StompAuthorizationInterceptor 가 먼저 검사하므로 여기 도달하면 참가자다.
     * (노래퀴즈는 /topic/rooms/{id} 를 쓰고, ENTER 메시지에서 같은 처리를 한다)
     */
    @EventListener
    public void handleSubscribe(SessionSubscribeEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        String destination = accessor.getDestination();
        Map<String, Object> attributes = accessor.getSessionAttributes();
        if (destination == null || attributes == null) {
            return;
        }

        Matcher matcher = ROOM_CHANNEL.matcher(destination);
        Long userId = (Long) attributes.get("userId");
        if (!matcher.matches() || userId == null) {
            return;
        }

        Long roomId = Long.valueOf(matcher.group(1));
        attributes.put("roomId", roomId);
        roomLeaveScheduler.cancelLeave(roomId, userId);
    }
}
