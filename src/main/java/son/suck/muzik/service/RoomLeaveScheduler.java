package son.suck.muzik.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import son.suck.muzik.dto.ChatMessageDto;
import son.suck.muzik.dto.GameRoomDetailResponse;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 노래퀴즈 방의 "연결 끊김 -> 자동 퇴장"을 유예 시간 뒤에 처리한다.
 *
 * [기존 문제]
 * - 끊김 처리기가 2곳(GameWebSocketController, WebSocketEventListener)에서 각각 leaveRoom 호출
 *   -> 두 번째 호출은 항상 "참여자가 아닙니다" 예외
 *   -> WebSocketEventListener 는 @Transactional 안에서 이 예외를 catch 했지만 트랜잭션이 rollback-only 로
 *      표시되어, 같은 트랜잭션의 다른 변경까지 롤백되고 UnexpectedRollbackException 발생
 * - 게임 화면에서 새로고침하면 끊기는 즉시 참가자에서 삭제(혼자면 방 자체가 삭제)
 *   -> 다시 연결해도 "참가자가 아님"으로 채팅·게임 불가
 *
 * [해결]
 * - 끊김 시 즉시 퇴장하지 않고 GRACE(5초) 뒤 퇴장 예약
 * - 그 안에 같은 방에 다시 ENTER 하면 예약 취소 (새로고침 복구)
 * - 퇴장 처리는 리스너 트랜잭션 밖에서 서비스 호출 단위로 실행 -> 예외가 다른 처리를 롤백시키지 않음
 */
@Slf4j
@Component
public class RoomLeaveScheduler {

    static final Duration DEFAULT_GRACE = Duration.ofSeconds(5);

    private final TaskScheduler taskScheduler;
    private final GameRoomService gameRoomService;
    private final SimpMessageSendingOperations messagingTemplate;
    private final Duration grace;

    /** "roomId:userId" -> 예약된 퇴장 */
    private final ConcurrentHashMap<String, Pending> pending = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    private record Pending(long id, ScheduledFuture<?> future) {
    }

    @Autowired
    public RoomLeaveScheduler(@Qualifier("taskScheduler") TaskScheduler taskScheduler,
                              GameRoomService gameRoomService,
                              SimpMessageSendingOperations messagingTemplate) {
        this(taskScheduler, gameRoomService, messagingTemplate, DEFAULT_GRACE);
    }

    RoomLeaveScheduler(TaskScheduler taskScheduler,
                       GameRoomService gameRoomService,
                       SimpMessageSendingOperations messagingTemplate,
                       Duration grace) {
        this.taskScheduler = taskScheduler;
        this.gameRoomService = gameRoomService;
        this.messagingTemplate = messagingTemplate;
        this.grace = grace;
    }

    /** 연결이 끊긴 참가자의 퇴장을 유예 시간 뒤로 예약 (같은 사용자·방의 이전 예약은 교체) */
    public void scheduleLeave(Long roomId, Long userId, String nickname) {
        String key = key(roomId, userId);
        long id = sequence.incrementAndGet();

        ScheduledFuture<?> future = taskScheduler.schedule(
                () -> runIfStillPending(key, id, roomId, userId, nickname),
                Instant.now().plus(grace));

        Pending previous = pending.put(key, new Pending(id, future));
        if (previous != null) {
            previous.future().cancel(false);
        }
    }

    /** 유예 시간 안에 다시 입장(새로고침 등)하면 예약된 퇴장 취소 */
    public void cancelLeave(Long roomId, Long userId) {
        Pending removed = pending.remove(key(roomId, userId));
        if (removed != null) {
            removed.future().cancel(false);
            log.info("재입장으로 자동 퇴장 취소 - Room ID: {}, User ID: {}", roomId, userId);
        }
    }

    private void runIfStillPending(String key, long id, Long roomId, Long userId, String nickname) {
        // 취소되었거나 새 예약으로 교체된 경우 실행하지 않음 (원자적으로 "내 예약"일 때만 제거)
        boolean[] mine = {false};
        pending.computeIfPresent(key, (k, p) -> {
            if (p.id() == id) {
                mine[0] = true;
                return null;
            }
            return p;
        });
        if (mine[0]) {
            leaveNow(roomId, userId, nickname);
        }
    }

    private void leaveNow(Long roomId, Long userId, String nickname) {
        try {
            // 방 퇴장 (참가자 삭제, 방장 위임, 빈 방 삭제) - 서비스 자체 트랜잭션
            gameRoomService.leaveRoom(roomId, userId);
        } catch (IllegalArgumentException e) {
            // [나가기] 버튼(REST)으로 이미 퇴장했거나 방이 이미 삭제된 경우 -> 정상 상황
            log.debug("자동 퇴장 생략 (이미 퇴장): Room ID: {}, User ID: {}", roomId, userId);
            return;
        }

        log.info("연결 끊김 자동 퇴장 - Room ID: {}, User ID: {}", roomId, userId);
        String leaverName = (nickname != null) ? nickname : "참여자";

        try {
            GameRoomDetailResponse roomDetail = gameRoomService.getRoomDetail(roomId);

            ChatMessageDto leaveNotice = new ChatMessageDto();
            leaveNotice.setRoomId(roomId);
            leaveNotice.setSender(leaverName);
            leaveNotice.setType("LEAVE");
            leaveNotice.setMessage(leaverName + "님의 연결이 끊어져 퇴장하셨습니다.");
            messagingTemplate.convertAndSend("/topic/rooms/" + roomId, leaveNotice);

            // 방 유저 목록 & 방장 표시 갱신
            messagingTemplate.convertAndSend("/topic/rooms/" + roomId + "/info", roomDetail);
        } catch (IllegalArgumentException e) {
            // 마지막 사람이 나가서 방이 삭제된 경우 (정상)
            log.info("모든 유저가 나가서 방이 정리되었습니다. Room ID: {}", roomId);
        }

        messagingTemplate.convertAndSend("/topic/lobby", gameRoomService.getWaitingRooms());
    }

    private static String key(Long roomId, Long userId) {
        return roomId + ":" + userId;
    }
}
