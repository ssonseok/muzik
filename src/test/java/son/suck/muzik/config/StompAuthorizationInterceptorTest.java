package son.suck.muzik.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import son.suck.muzik.domain.GameParticipant;
import son.suck.muzik.repository.GameParticipantRepository;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * STOMP 인가 테스트: SEND 목적지 제한, 방 채널 참가자 검사, 개인 큐 보호
 * userId 7 = 1번 방 참가자, userId 8 = 외부인
 */
class StompAuthorizationInterceptorTest {

    private static final long PARTICIPANT = 7L;
    private static final long OUTSIDER = 8L;

    private GameParticipantRepository repository;
    private StompAuthorizationInterceptor interceptor;
    private final MessageChannel channel = mock(MessageChannel.class);

    @BeforeEach
    void setUp() {
        repository = mock(GameParticipantRepository.class);
        given(repository.findByGameRoomIdAndUserId(1L, PARTICIPANT))
                .willReturn(Optional.of(mock(GameParticipant.class)));
        interceptor = new StompAuthorizationInterceptor(repository);
    }

    private Message<byte[]> frame(StompCommand command, String destination, Long userId) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setDestination(destination);
        Map<String, Object> attributes = new HashMap<>();
        if (userId != null) {
            attributes.put("userId", userId);
        }
        accessor.setSessionAttributes(attributes);
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private void assertAllowed(StompCommand command, String destination, Long userId) {
        assertThatCode(() -> interceptor.preSend(frame(command, destination, userId), channel))
                .doesNotThrowAnyException();
    }

    private void assertDenied(StompCommand command, String destination, Long userId) {
        assertThatThrownBy(() -> interceptor.preSend(frame(command, destination, userId), channel))
                .isInstanceOf(MessageDeliveryException.class);
    }

    // ===== SEND =====

    @Test
    @DisplayName("SEND: 서버 컨트롤러(/app/**)로는 전송 가능")
    void sendToAppIsAllowed() {
        assertAllowed(StompCommand.SEND, "/app/room/1/chat", PARTICIPANT);
        assertAllowed(StompCommand.SEND, "/app/game/chat", PARTICIPANT);
    }

    @Test
    @DisplayName("SEND: 브로커 채널로 직접 발행 차단 (가짜 게임 종료·가짜 채팅 방지)")
    void sendToBrokerIsDenied() {
        assertDenied(StompCommand.SEND, "/sub/room/1/game-end", PARTICIPANT);
        assertDenied(StompCommand.SEND, "/sub/room/1/chat", PARTICIPANT);
        assertDenied(StompCommand.SEND, "/topic/rooms/1", PARTICIPANT);
        assertDenied(StompCommand.SEND, "/user/queue/mafia-chat", PARTICIPANT);
    }

    // ===== SUBSCRIBE =====

    @Test
    @DisplayName("SUBSCRIBE: 방 참가자는 방 채널 구독 가능")
    void participantCanSubscribeRoom() {
        assertAllowed(StompCommand.SUBSCRIBE, "/sub/room/1/chat", PARTICIPANT);
        assertAllowed(StompCommand.SUBSCRIBE, "/sub/room/1/game", PARTICIPANT);
    }

    @Test
    @DisplayName("SUBSCRIBE: 외부인은 남의 방 채널을 엿볼 수 없음")
    void outsiderCannotSubscribeRoom() {
        assertDenied(StompCommand.SUBSCRIBE, "/sub/room/1/chat", OUTSIDER);
        assertDenied(StompCommand.SUBSCRIBE, "/sub/room/1/phase", OUTSIDER);
    }

    @Test
    @DisplayName("SUBSCRIBE: 로그인 정보가 없으면 방 채널 구독 불가")
    void anonymousCannotSubscribeRoom() {
        assertDenied(StompCommand.SUBSCRIBE, "/sub/room/1/chat", null);
    }

    @Test
    @DisplayName("SUBSCRIBE: /queue/** 직접 구독 차단, 개인 메시지는 /user/queue/** 로만")
    void privateQueue() {
        assertDenied(StompCommand.SUBSCRIBE, "/queue/mafia-chat", PARTICIPANT);
        assertAllowed(StompCommand.SUBSCRIBE, "/user/queue/mafia-chat", PARTICIPANT);
    }

    @Test
    @DisplayName("SUBSCRIBE: 방과 무관한 채널(로비)은 참가자 검사 없이 허용")
    void lobbyIsAllowed() {
        assertAllowed(StompCommand.SUBSCRIBE, "/topic/lobby", OUTSIDER);
        verify(repository, never()).findByGameRoomIdAndUserId(any(), any());
    }
}
