package son.suck.muzik.config;

import java.security.Principal;

/**
 * STOMP 세션의 사용자 식별자.
 * CONNECT 때 JWT로 검증한 userId를 세션에 묶어두면
 * convertAndSendToUser(userId, "/queue/...") 로 "그 사용자에게만" 메시지를 보낼 수 있다.
 */
public record StompPrincipal(Long userId) implements Principal {

    @Override
    public String getName() {
        return String.valueOf(userId);
    }
}
