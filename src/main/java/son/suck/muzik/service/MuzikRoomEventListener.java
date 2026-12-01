package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import son.suck.muzik.domain.RoomType;

/**
 * 노래퀴즈 방이 생성/입장/퇴장으로 바뀌면 로비의 방 목록을 갱신한다.
 * (기존: GameRoomController 3곳 + GameWebSocketController + RoomLeaveScheduler 에서 각각 방송)
 */
@Component
@RequiredArgsConstructor
public class MuzikRoomEventListener {

    private final GameRoomService gameRoomService;
    private final SimpMessageSendingOperations messagingTemplate;

    @EventListener
    public void onRoomChanged(RoomChangedEvent event) {
        if (event.roomType() != RoomType.muzik) {
            return;
        }
        messagingTemplate.convertAndSend("/topic/lobby", gameRoomService.getWaitingRooms());
    }
}
