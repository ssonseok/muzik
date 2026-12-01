package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import son.suck.muzik.domain.RoomType;
import son.suck.muzik.dto.ChatMessageDto;

/**
 * 노래퀴즈 방 변경 처리
 * - 생성/입장/퇴장: 로비의 방 목록 갱신
 *   (기존: GameRoomController 3곳 + GameWebSocketController + RoomLeaveScheduler 에서 각각 방송)
 * - 퇴장: 방 채팅에 퇴장 안내 ([나가기] 버튼·연결 끊김 자동 퇴장 모두)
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
        } else if (event.change() == RoomChangedEvent.Change.LEFT) {
            messagingTemplate.convertAndSend("/topic/rooms/" + event.roomId(), leaveNotice(event));
        }
        messagingTemplate.convertAndSend("/topic/lobby", gameRoomService.getWaitingRooms());
    }

    private static ChatMessageDto leaveNotice(RoomChangedEvent event) {
        String name = (event.nickname() != null) ? event.nickname() : "참여자";
        ChatMessageDto notice = new ChatMessageDto();
        notice.setRoomId(event.roomId());
        notice.setSender(name);
        notice.setType("LEAVE");
        notice.setMessage(name + "님이 퇴장하셨습니다.");
        return notice;
    }
}
