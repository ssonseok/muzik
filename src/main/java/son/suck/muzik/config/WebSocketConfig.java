package son.suck.muzik.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final JwtTokenProvider jwtTokenProvider;
    private final MafiaWebSocketInterceptor mafiaWebSocketInterceptor;

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*")
                .withSockJS();
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.setApplicationDestinationPrefixes("/app");
        registry.enableSimpleBroker("/topic", "/sub");
    }

    @Override
    public void configureClientInboundChannel(
            ChannelRegistration registration) {

        // JWT CONNECT 처리: 유효한 토큰이 없으면 웹소켓 연결 자체를 거부
        registration.interceptors(
                new ChannelInterceptor() {

                    @Override
                    public Message<?> preSend(
                            Message<?> message,
                            MessageChannel channel) {

                        StompHeaderAccessor accessor =
                                MessageHeaderAccessor.getAccessor(
                                        message,
                                        StompHeaderAccessor.class
                                );

                        if (accessor != null &&
                                StompCommand.CONNECT.equals(
                                        accessor.getCommand())) {

                            String token = JwtTokenProvider.stripBearer(
                                    accessor.getFirstNativeHeader("Authorization"));

                            UserPrincipal principal = jwtTokenProvider.getPrincipal(token)
                                    .orElseThrow(() -> new MessageDeliveryException(
                                            "유효하지 않거나 만료된 토큰입니다."));

                            if (accessor.getSessionAttributes() != null) {
                                accessor.getSessionAttributes()
                                        .put("userId", principal.getUserId());
                            }
                        }

                        return message;
                    }
                },

                // 마피아 전용 SUBSCRIBE 검사
                mafiaWebSocketInterceptor
        );
    }
}
