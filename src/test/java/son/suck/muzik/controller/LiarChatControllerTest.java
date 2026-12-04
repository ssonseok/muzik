package son.suck.muzik.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import son.suck.muzik.dto.LiarChatRequest;
import son.suck.muzik.service.LiarGameService;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 라이어 채팅: 보낸 사람은 클라이언트 값이 아니라 STOMP 세션(JWT)의 userId */
class LiarChatControllerTest {

    private final LiarGameService service = mock(LiarGameService.class);
    private final LiarChatController controller = new LiarChatController(service);

    @Test
    @DisplayName("세션의 userId 로 채팅을 보낸다")
    void usesSessionUserId() {
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create();
        Map<String, Object> attributes = new HashMap<>();
        attributes.put("userId", 7L);
        accessor.setSessionAttributes(attributes);

        controller.chat(3L, new LiarChatRequest("안녕"), accessor);

        verify(service).sendChat(3L, 7L, "안녕");
    }

    @Test
    @DisplayName("로그인 정보가 없는 세션은 거부")
    void rejectsAnonymous() {
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create();
        accessor.setSessionAttributes(new HashMap<>());

        assertThatThrownBy(() -> controller.chat(3L, new LiarChatRequest("안녕"), accessor))
                .isInstanceOf(IllegalStateException.class);
        verify(service, never()).sendChat(any(), any(), any());
    }
}
