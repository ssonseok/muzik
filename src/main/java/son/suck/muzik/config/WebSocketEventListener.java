package son.suck.muzik.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.socket.messaging.SessionConnectEvent;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import son.suck.muzik.dto.ChatMessageDto;
import son.suck.muzik.dto.GameRoomDetailResponse;
import son.suck.muzik.dto.GameRoomResponse;
import son.suck.muzik.service.GameRoomService;
import son.suck.muzik.service.PresenceService;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class WebSocketEventListener {

    private final GameRoomService gameRoomService;
    private final SimpMessagingTemplate messagingTemplate;
    private final PresenceService presenceService;

    /**
     * 웹소켓 연결 -> 접속 세션 등록 (메모리)
     * 기존: DB 상태를 ONLINE 으로 덮어써서, 방 입장(IN_ROOM) 직후 게임 화면 소켓이 연결되면
     *       IN_ROOM 이 ONLINE 으로 지워졌음 -> 이제 DB 활동 상태는 건드리지 않는다.
     */
    @EventListener
    public void handleWebSocketConnectListener(SessionConnectEvent event) {
        StompHeaderAccessor headerAccessor = StompHeaderAccessor.wrap(event.getMessage());

        if (headerAccessor.getSessionAttributes() != null) {
            Long userId = (Long) headerAccessor.getSessionAttributes().get("userId");

            if (userId != null) {
                presenceService.connected(userId, headerAccessor.getSessionId());
                log.info("웹소켓 연결 - 유저 ID: {}, 세션: {}", userId, headerAccessor.getSessionId());
            }
        }
    }

    @EventListener
    @Transactional
    public void handleWebSocketDisconnectListener(SessionDisconnectEvent event) {
        // 접속 세션 해제 (메모리, 트랜잭션과 무관하므로 아래 로직이 롤백돼도 항상 반영됨)
        presenceService.disconnected(event.getSessionId());

        StompHeaderAccessor headerAccessor = StompHeaderAccessor.wrap(event.getMessage());

        if (headerAccessor.getSessionAttributes() == null) return;

        Long roomId = (Long) headerAccessor.getSessionAttributes().get("roomId");
        Long userId = (Long) headerAccessor.getSessionAttributes().get("userId");
        String nickname = (String) headerAccessor.getSessionAttributes().get("nickname");
        String leaverName = (nickname != null) ? nickname : "참여자";

        if (roomId != null && userId != null) {
            log.info("비정상 연결 종료 감지 - Room ID: {}, User ID: {}", roomId, userId);

            try {
                // 방 퇴장 로직 (DB 삭제, 방장 위임, 빈 방 삭제)
                gameRoomService.leaveRoom(roomId, userId);

                // 방이 아직 남아있는지 확인 후 내부 방송
                try {
                    GameRoomDetailResponse roomDetail = gameRoomService.getRoomDetail(roomId);

                    // 방 채팅창에 퇴장 알림
                    ChatMessageDto leaveNotice = new ChatMessageDto();
                    leaveNotice.setRoomId(roomId);
                    leaveNotice.setType("LEAVE");
                    leaveNotice.setMessage(leaverName + "님이 방을 나갔습니다.");
                    messagingTemplate.convertAndSend("/topic/rooms/" + roomId, leaveNotice);

                    //방 유저 목록  & 방장  표시 실시간 갱신용 방송
                    messagingTemplate.convertAndSend("/topic/rooms/" + roomId + "/info", roomDetail);

                } catch (IllegalArgumentException e) {
                    // 마지막 사람이 나가서 방이 DB에서 삭제되었을 때 예외 처리 (정상 상황)
                    log.info("모든 유저가 나가서 방이 정리되었습니다. Room ID: {}", roomId);
                }

                // 게임방 상황들
                List<GameRoomResponse> updatedRooms = gameRoomService.getWaitingRooms();
                messagingTemplate.convertAndSend("/topic/lobby", updatedRooms);

            } catch (Exception e) {
                log.error("자동 퇴장 처리 중 오류 발생: {}", e.getMessage());
            }
        }
        // 기존: 여기서 DB 상태를 OFFLINE 으로 덮어씀
        //  -> 페이지 이동(새 소켓 연결 후 옛 소켓 끊김)만 해도 OFFLINE, 탭 하나만 닫아도 OFFLINE 이 되던 원인
        //  -> 이제 접속 여부는 PresenceService 가 세션 수 + 유예 시간으로 판단한다.
    }
}
