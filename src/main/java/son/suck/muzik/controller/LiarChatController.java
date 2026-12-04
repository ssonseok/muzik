package son.suck.muzik.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;
import son.suck.muzik.dto.LiarChatRequest;
import son.suck.muzik.service.LiarGameService;

import java.util.Map;

/** 라이어 방 채팅 (/app/liar/{roomId}/chat). 단계별 허용 여부(설명 중 차례인 사람만)는 서비스가 검사한다 */
@Controller
@RequiredArgsConstructor
public class LiarChatController {

    private final LiarGameService liarGameService;

    @MessageMapping("/liar/{roomId}/chat")
    public void chat(@DestinationVariable Long roomId, LiarChatRequest request, SimpMessageHeaderAccessor accessor) {
        Map<String, Object> attributes = accessor.getSessionAttributes();
        Object userId = attributes == null ? null : attributes.get("userId");
        if (userId == null) {
            throw new IllegalStateException("로그인이 필요합니다.");
        }
        liarGameService.sendChat(roomId, (Long) userId, request.message());
    }
}
