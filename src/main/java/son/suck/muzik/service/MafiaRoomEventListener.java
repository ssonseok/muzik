package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import son.suck.muzik.domain.RoomType;

/**
 * 마피아 방에 누가 들어오거나 나가면 방 안의 참가자 목록을 방송한다 (1 쿼리).
 *
 * 기존: "UPDATE" 문자열만 보내서 방 인원 N명이 각자 GET /participants + GET /my-info 를 다시 호출
 *       -> 12명 방 기준 입장 1회에 HTTP 24건, 쿼리 198개 (docs/performance.md)
 * 같은 트랜잭션 안에서 실행되며, JPQL 조회 직전 자동 flush 로 방금 추가/삭제/방장 위임된 내용이 반영된다.
 */
@Component
@RequiredArgsConstructor
public class MafiaRoomEventListener {

    private final MafiaRoomService mafiaRoomService;
    private final SimpMessageSendingOperations messagingTemplate;

    @EventListener
    public void onRoomChanged(RoomChangedEvent event) {
        if (event.roomType() != RoomType.mafia
                || event.change() == RoomChangedEvent.Change.CREATED
                || event.roomDeleted()) {
            return;
        }
        messagingTemplate.convertAndSend(
                "/sub/room/" + event.roomId() + "/participants",
                mafiaRoomService.getParticipants(event.roomId()));
    }
}
