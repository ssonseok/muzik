package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import son.suck.muzik.domain.RoomType;

/**
 * 노래퀴즈 방 변경 처리
 * - 생성/입장/퇴장: 로비의 방 목록 갱신
 *   (기존: GameRoomController 3곳 + GameWebSocketController + RoomLeaveScheduler 에서 각각 방송)
 * - 방 삭제: 메모리에 남은 진행 중 게임 정리 (커밋 후)
 */
@Component
@RequiredArgsConstructor
public class MuzikRoomEventListener {

    private final GameRoomService gameRoomService;
    private final GamePlayService gamePlayService;
    private final SimpMessageSendingOperations messagingTemplate;

    @EventListener
    public void onRoomChanged(RoomChangedEvent event) {
        if (event.roomType() != RoomType.muzik) {
            return;
        }
        if (event.roomDeleted()) {
            AfterCommit.run(() -> gamePlayService.closeGame(event.roomId()));
        }
        messagingTemplate.convertAndSend("/topic/lobby", gameRoomService.getWaitingRooms());
    }
}
