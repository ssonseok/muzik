package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import son.suck.muzik.domain.RoomType;

import java.util.Map;

/**
 * 마피아 방 변경 처리
 *
 * - 입장/퇴장: 방 안의 참가자 목록 방송 (1 쿼리)
 *   기존: "UPDATE" 문자열만 보내서 방 인원 N명이 각자 GET /participants + GET /my-info 를 다시 호출
 *         -> 12명 방 기준 입장 1회에 HTTP 24건, 쿼리 198개 (docs/performance.md)
 *   같은 트랜잭션 안에서 실행되며, JPQL 조회 직전 자동 flush 로 방금 추가/삭제/방장 위임된 내용이 반영된다.
 *
 * - 방 삭제: 단계 타이머 중지 + 밤 행동·투표 기록 정리 (커밋 후)
 *   기존: 게임 도중 모두 나가 방이 삭제돼도 타이머가 없는 방을 대상으로 밤->낮->투표를 계속 실행
 */
@Component
@RequiredArgsConstructor
public class MafiaRoomEventListener {

    private final MafiaRoomService mafiaRoomService;
    private final MafiaPhaseService mafiaPhaseService;
    private final MafiaPlayService mafiaPlayService;
    private final SimpMessageSendingOperations messagingTemplate;

    @EventListener
    public void onRoomChanged(RoomChangedEvent event) {
        if (event.roomType() != RoomType.mafia) {
            return;
        }
        Long roomId = event.roomId();

        if (event.roomDeleted()) {
            AfterCommit.run(() -> {
                mafiaPhaseService.stopTimer(roomId);
                mafiaPlayService.resetGameData(roomId);
            });
            return;
        }
        if (event.change() == RoomChangedEvent.Change.CREATED) {
            return;
        }
        messagingTemplate.convertAndSend(
                "/sub/room/" + roomId + "/participants",
                mafiaRoomService.getParticipants(roomId));

        if (event.leftDuringGame()) {
            // 채팅창 안내 (게임 종료 안내보다 먼저 보이도록 승패 판정 전에 전송)
            messagingTemplate.convertAndSend(
                    "/sub/room/" + roomId + "/game",
                    Map.of("type", "PLAYER_LEFT",
                            "message", "💀 " + event.nickname() + "님이 탈주하여 사망하였습니다."));
        }

        // 게임 도중 이탈(탈주) -> 그 자리에서 승패 판정. 끝났으면 커밋 후 단계 타이머·메모리 정리
        if (event.leftDuringGame() && mafiaPlayService.handleParticipantLeft(roomId)) {
            AfterCommit.run(() -> {
                mafiaPhaseService.stopTimer(roomId);
                mafiaPlayService.resetGameData(roomId);
            });
        }
    }
}
