package son.suck.muzik.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import son.suck.muzik.service.FriendStatusNotifier;
import son.suck.muzik.service.PresenceService;
import son.suck.muzik.service.RoomLeaveScheduler;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 마피아 방 화면의 연결을 "방 안에 있는 연결"로 인식하는지
 * (기존: 마피아는 세션에 roomId 가 없어 끊겨도 자동 퇴장이 예약되지 않음)
 */
class WebSocketEventListenerTest {

    private static final long USER = 7L;

    private RoomLeaveScheduler scheduler;
    private WebSocketEventListener listener;
    private Map<String, Object> session;

    @BeforeEach
    void setUp() {
        scheduler = mock(RoomLeaveScheduler.class);
        listener = new WebSocketEventListener(mock(PresenceService.class), scheduler, mock(FriendStatusNotifier.class));
        session = new HashMap<>();
        session.put("userId", USER);
    }

    private Message<byte[]> frame(StompCommand command, String destination) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setSessionId("s1");
        accessor.setSessionAttributes(session);
        if (destination != null) {
            accessor.setDestination(destination);
        }
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    @Test
    @DisplayName("마피아 방 채널 구독 -> 세션에 방 기록 + (새로고침이면) 예약된 퇴장 취소")
    void mafiaSubscribeMarksRoom() {
        listener.handleSubscribe(new SessionSubscribeEvent(this, frame(StompCommand.SUBSCRIBE, "/sub/room/42/participants")));

        assertThat(session.get("roomId")).isEqualTo(42L);
        verify(scheduler).cancelLeave(42L, USER);
    }

    @Test
    @DisplayName("방 채널이 아닌 구독(로비, 개인 큐)은 무시")
    void otherSubscriptionsIgnored() {
        listener.handleSubscribe(new SessionSubscribeEvent(this, frame(StompCommand.SUBSCRIBE, "/topic/lobby")));
        listener.handleSubscribe(new SessionSubscribeEvent(this, frame(StompCommand.SUBSCRIBE, "/user/queue/police")));

        assertThat(session).doesNotContainKey("roomId");
        verify(scheduler, never()).cancelLeave(any(), any());
    }

    @Test
    @DisplayName("방 채널을 구독했던 연결이 끊기면 자동 퇴장 예약")
    void disconnectAfterSubscribeSchedulesLeave() {
        listener.handleSubscribe(new SessionSubscribeEvent(this, frame(StompCommand.SUBSCRIBE, "/sub/room/42/phase")));

        listener.handleWebSocketDisconnectListener(
                new SessionDisconnectEvent(this, frame(StompCommand.DISCONNECT, null), "s1", CloseStatus.NORMAL));

        verify(scheduler).scheduleLeave(42L, USER);
    }

    @Test
    @DisplayName("방에 들어가지 않은 연결(게임 메뉴 등 접속 상태용)이 끊기면 퇴장 예약 없음")
    void plainDisconnect() {
        listener.handleWebSocketDisconnectListener(
                new SessionDisconnectEvent(this, frame(StompCommand.DISCONNECT, null), "s1", CloseStatus.NORMAL));

        verify(scheduler, never()).scheduleLeave(any(), any());
    }
}
