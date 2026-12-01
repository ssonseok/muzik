package son.suck.muzik.config;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;
import son.suck.muzik.repository.GameParticipantRepository;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STOMP 인가(Authorization) 검사
 *
 * 1) SEND: 클라이언트는 /app/** (서버 컨트롤러)로만 보낼 수 있다.
 *    -> /sub/**, /topic/** 로 직접 보내면 simple broker가 서버 검증 없이 그대로 방송하므로
 *       가짜 게임 종료·가짜 채팅을 막기 위해 차단한다.
 *
 * 2) SUBSCRIBE:
 *    - /sub/room/{roomId}/** : 해당 방 참가자만 구독 가능
 *    - /queue/** 직접 구독 금지 (개인 메시지는 반드시 /user/queue/** 로만 받음)
 *
 * 역할별 비밀 메시지(마피아 채팅·경찰·군인)는 방 채널이 아닌 사용자별 전송(/user/queue/**)으로 바뀌어,
 * "구독 시점에 역할 검사 -> 다시하기로 역할이 바뀌어도 구독이 남는" 문제가 구조적으로 사라졌다.
 */
@Component
@RequiredArgsConstructor
public class StompAuthorizationInterceptor implements ChannelInterceptor {

    private static final Pattern ROOM_CHANNEL = Pattern.compile("^/sub/room/(\\d+)/.+$");

    private final GameParticipantRepository gameParticipantRepository;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {

        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);

        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        String destination = accessor.getDestination();

        if (StompCommand.SEND.equals(accessor.getCommand())) {
            if (destination == null || !destination.startsWith("/app/")) {
                throw new MessageDeliveryException("허용되지 않은 전송 경로입니다: " + destination);
            }
            return message;
        }

        if (StompCommand.SUBSCRIBE.equals(accessor.getCommand()) && destination != null) {

            if (destination.startsWith("/queue/")) {
                throw new MessageDeliveryException("개인 메시지는 /user/queue 로만 구독할 수 있습니다.");
            }

            Matcher matcher = ROOM_CHANNEL.matcher(destination);
            if (matcher.matches()) {
                Long roomId = Long.valueOf(matcher.group(1));
                Long userId = getUserId(accessor);

                if (gameParticipantRepository.findByGameRoomIdAndUserId(roomId, userId).isEmpty()) {
                    throw new MessageDeliveryException("해당 게임방의 참가자가 아닙니다.");
                }
            }
        }

        return message;
    }

    private Long getUserId(StompHeaderAccessor accessor) {
        Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
        Object userId = (sessionAttributes == null) ? null : sessionAttributes.get("userId");

        if (userId == null) {
            throw new MessageDeliveryException("로그인이 필요합니다.");
        }
        return (Long) userId;
    }
}
