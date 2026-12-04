package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import son.suck.muzik.domain.RoomType;
import son.suck.muzik.repository.LiarRoomConfigRepository;

/**
 * 라이어 방 변경 처리 (마피아와 같은 방식)
 * - 입장/퇴장: 방 안의 참가자 목록 방송 (역할 없음)
 * - 방 삭제: 라이어 방 설정 삭제 (같은 트랜잭션)
 */
@Component
@RequiredArgsConstructor
public class LiarRoomEventListener {

    private final LiarRoomService liarRoomService;
    private final LiarRoomConfigRepository configRepository;
    private final SimpMessageSendingOperations messagingTemplate;

    @EventListener
    public void onRoomChanged(RoomChangedEvent event) {
        if (event.roomType() != RoomType.liar) {
            return;
        }
        Long roomId = event.roomId();

        if (event.roomDeleted()) {
            configRepository.deleteById(roomId);
            return;
        }
        if (event.change() == RoomChangedEvent.Change.CREATED) {
            return;
        }
        messagingTemplate.convertAndSend("/sub/room/" + roomId + "/participants",
                liarRoomService.getParticipants(roomId));
    }
}
