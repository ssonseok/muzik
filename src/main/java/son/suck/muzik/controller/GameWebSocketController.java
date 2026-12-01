package son.suck.muzik.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Controller;
import son.suck.muzik.dto.ChatMessageDto;
import son.suck.muzik.service.GamePlayService;
import son.suck.muzik.service.GameRoomService;
import son.suck.muzik.service.RoomLeaveScheduler;

import java.util.Map;

@Slf4j
@Controller
@RequiredArgsConstructor
public class GameWebSocketController {

    private final SimpMessageSendingOperations messagingTemplate;
    private final GamePlayService gamePlayService;
    private final GameRoomService gameRoomService;
    private final RoomLeaveScheduler roomLeaveScheduler;

    /**
     * 유저가 게임방 안에서 채팅/명령을 치면 수신하는 웹소켓 단일 창구
     * 프론트엔드가 /app/game/chat 으로 메시지를 보내면 실행됨
     */
    @MessageMapping("/game/chat")
    public void broadcastMessage(@Payload ChatMessageDto message,
                                 SimpMessageHeaderAccessor headerAccessor) {

        Map<String, Object> sessionAttributes = headerAccessor.getSessionAttributes();

        // 보낸 사람은 클라이언트가 보낸 값이 아니라, CONNECT 시 JWT로 검증해 세션에 넣어둔 userId로 판단
        Long userId = (sessionAttributes == null) ? null : (Long) sessionAttributes.get("userId");
        if (userId == null) {
            throw new IllegalStateException("로그인이 필요합니다.");
        }
        message.setSenderId(userId);

        ChatMessageDto processedMessage;

        // 방 입장 (ENTER)
        if ("ENTER".equals(message.getType())) {
            // 새로고침 등으로 끊겼다가 유예 시간 안에 돌아온 경우 예약된 자동 퇴장 취소 (참가자 검증보다 먼저)
            roomLeaveScheduler.cancelLeave(message.getRoomId(), userId);

            // 참가자 검증 + DB의 닉네임으로 sender 설정
            processedMessage = gamePlayService.processEnter(message);

            // 퇴장 이벤트 처리 및 이후 메시지 검증용으로 세션에 저장 (userId는 덮어쓰지 않음)
            sessionAttributes.put("roomId", processedMessage.getRoomId());
            sessionAttributes.put("nickname", processedMessage.getSender());

            messagingTemplate.convertAndSend("/topic/lobby", gameRoomService.getWaitingRooms());
        } else {
            // ENTER 이후 메시지는 세션에 저장된(검증된) 방/닉네임만 사용 -> 다른 방 위조 전송 차단
            Long roomId = (Long) sessionAttributes.get("roomId");
            if (roomId == null) {
                throw new IllegalStateException("방 입장 정보가 없습니다.");
            }
            message.setRoomId(roomId);
            message.setSender((String) sessionAttributes.get("nickname"));
            processedMessage = handleGameMessage(message);
        }

        // 구독 주소 예시: /topic/rooms/1
        messagingTemplate.convertAndSend("/topic/rooms/" + message.getRoomId(), processedMessage);
    }

    private ChatMessageDto handleGameMessage(ChatMessageDto message) {
        ChatMessageDto processedMessage;

        // 게임 시작
        if ("START".equals(message.getType())) {
            processedMessage = gamePlayService.processStart(message);
        }
        // 라운드 스킵 투표
        else if ("SKIP".equals(message.getType())) {
            processedMessage = gamePlayService.processSkip(message);
        }
        // 일반 채팅 및 정답 검증
        else {
            processedMessage = gamePlayService.checkAnswer(message);
        }
        return processedMessage;
    }
    // 연결 끊김 처리는 WebSocketEventListener 한 곳에서만 수행 (기존 중복 처리기 제거)
}