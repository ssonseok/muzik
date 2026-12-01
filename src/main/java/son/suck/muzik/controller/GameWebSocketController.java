package son.suck.muzik.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Controller;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import son.suck.muzik.dto.ChatMessageDto;
import son.suck.muzik.service.GamePlayService;
import son.suck.muzik.service.GameRoomService;

import java.util.Map;

@Slf4j
@Controller
@RequiredArgsConstructor
public class GameWebSocketController {

    private final SimpMessageSendingOperations messagingTemplate;
    private final GamePlayService gamePlayService;
    private final GameRoomService gameRoomService;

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
    /**
     * 유저가 브라우저 탭을 닫거나 네트워크가 끊겨 웹소켓 세션이 종료될 때 자동 실행
     */
    @EventListener
    public void handleWebSocketDisconnectListener(SessionDisconnectEvent event) {
        StompHeaderAccessor headerAccessor = StompHeaderAccessor.wrap(event.getMessage());

        if (headerAccessor.getSessionAttributes() != null) {
            Long roomId = (Long) headerAccessor.getSessionAttributes().get("roomId");
            Long userId = (Long) headerAccessor.getSessionAttributes().get("userId");
            String nickname = (String) headerAccessor.getSessionAttributes().get("nickname");

            if (roomId != null && userId != null) {
                log.info("[WebSocket] 유저 세션 끊김 감지 - RoomId: {}, Nickname: {}", roomId, nickname);

                // 1. 기존 leaveRoom API 서비스 로직 재활용 (DB에서 참가자 삭제 및 방장 위임 등)
                gameRoomService.leaveRoom(roomId, userId);

                // 2. 퇴장 메세지를 해당 방 유저들에게 브로드캐스트
                ChatMessageDto leaveNotice = new ChatMessageDto();
                leaveNotice.setRoomId(roomId);
                leaveNotice.setSender(nickname);
                leaveNotice.setType("LEAVE");
                leaveNotice.setMessage(nickname + "님의 연결이 끊어져 퇴장하셨습니다.");

                messagingTemplate.convertAndSend("/topic/rooms/" + roomId, leaveNotice);

                // 3. 로비 유저들에게도 변경된 방 목록 방송
                messagingTemplate.convertAndSend("/topic/lobby", gameRoomService.getWaitingRooms());
            }
        }
    }
}