package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import son.suck.muzik.domain.RoomType;
import son.suck.muzik.dto.LiarChatMessage;
import son.suck.muzik.repository.LiarRoomConfigRepository;

/**
 * 라이어 방 변경 처리 (마피아와 같은 방식)
 * - 입장/퇴장: 방 안의 참가자 목록 방송 (역할 없음)
 * - 게임 도중 퇴장(탈주): 안내 + 엔진에 알려 즉시 판정 (라이어가 나가면 시민 승리 등)
 * - 방 삭제: 라이어 방 설정 삭제(같은 트랜잭션) + 커밋 후 진행 중 게임의 타이머·메모리 정리
 */
@Component
@RequiredArgsConstructor
public class LiarRoomEventListener {

    private final LiarRoomService liarRoomService;
    private final LiarGameService liarGameService;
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
            AfterCommit.run(() -> liarGameService.closeGame(roomId));
            return;
        }
        if (event.change() == RoomChangedEvent.Change.CREATED) {
            return;
        }
        messagingTemplate.convertAndSend("/sub/room/" + roomId + "/participants",
                liarRoomService.getParticipants(roomId));

        if (event.leftDuringGame()) {
            messagingTemplate.convertAndSend("/sub/room/" + roomId + "/chat",
                    LiarChatMessage.system("🏃 " + event.nickname() + "님이 게임을 나갔어요."));
            liarGameService.handleParticipantLeft(roomId, event.userId());
        }
    }
}
