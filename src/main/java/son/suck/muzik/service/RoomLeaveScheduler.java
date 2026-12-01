package son.suck.muzik.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import son.suck.muzik.domain.RoomStatus;
import son.suck.muzik.service.RoomService.RoomSnapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 모든 게임 공통: "연결 끊김 -> 자동 퇴장"을 유예 시간 뒤에 처리한다.
 *
 * [기존 문제]
 * - (노래퀴즈) 끊김 처리기가 2곳에서 각각 leaveRoom 호출 -> rollback-only 로 다른 변경까지 롤백
 * - (노래퀴즈) 새로고침하면 끊기는 즉시 참가자에서 삭제 -> 다시 연결해도 채팅·게임 불가
 * - (마피아) 끊김 처리 자체가 없어 브라우저를 닫아도 방에 남음 -> 유령 방·유령 참가자,
 *   친구 목록에 계속 "방 입장" 표시
 *
 * [규칙]
 * - 끊기면 GRACE(5초) 뒤 퇴장 예약, 그 안에 같은 방으로 다시 연결되면 취소 (새로고침 복구)
 * - 자리 유지 게임(RoomType.keepsSeatWhilePlaying, 마피아)이 진행 중이면 퇴장시키지 않고
 *   RECHECK 마다 다시 확인 -> 게임이 끝난 뒤에도 돌아오지 않았으면 그때 퇴장
 *   (게임 중 참가자가 사라지면 직업·승패 판정이 깨짐)
 * - 단, 진행 중인 방의 참가자 전원이 끊겼으면 즉시 모두 퇴장 -> 방 삭제 이벤트로 타이머까지 정리
 *   (아무도 없는 방에서 밤->낮->투표가 끝없이 반복되는 것을 방지)
 * - 퇴장 처리는 리스너 트랜잭션 밖에서 서비스 호출 단위로 실행 -> 예외가 다른 처리를 롤백시키지 않음
 */
@Slf4j
@Component
public class RoomLeaveScheduler {

    static final Duration DEFAULT_GRACE = Duration.ofSeconds(5);
    static final Duration DEFAULT_RECHECK = Duration.ofSeconds(30);

    private final TaskScheduler taskScheduler;
    private final RoomService roomService;
    private final Duration grace;
    private final Duration recheck;

    /** "roomId:userId" -> 예약된 퇴장 (= 끊긴 뒤 아직 돌아오지 않은 참가자) */
    private final ConcurrentHashMap<String, Pending> pending = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    private record Pending(long id, ScheduledFuture<?> future) {
    }

    @Autowired
    public RoomLeaveScheduler(@Qualifier("taskScheduler") TaskScheduler taskScheduler,
                              RoomService roomService) {
        this(taskScheduler, roomService, DEFAULT_GRACE, DEFAULT_RECHECK);
    }

    RoomLeaveScheduler(TaskScheduler taskScheduler, RoomService roomService, Duration grace, Duration recheck) {
        this.taskScheduler = taskScheduler;
        this.roomService = roomService;
        this.grace = grace;
        this.recheck = recheck;
    }

    /** 연결이 끊긴 참가자의 퇴장을 유예 시간 뒤로 예약 (같은 사용자·방의 이전 예약은 교체) */
    public void scheduleLeave(Long roomId, Long userId) {
        String key = key(roomId, userId);
        Pending next = newPending(key, roomId, userId, grace);
        Pending previous = pending.put(key, next);
        if (previous != null) {
            previous.future().cancel(false);
        }
    }

    /** 유예 시간 안에 같은 방으로 다시 연결(새로고침 등)되면 예약된 퇴장 취소 */
    public void cancelLeave(Long roomId, Long userId) {
        Pending removed = pending.remove(key(roomId, userId));
        if (removed != null) {
            removed.future().cancel(false);
            log.info("재연결로 자동 퇴장 취소 - Room ID: {}, User ID: {}", roomId, userId);
        }
    }

    private Pending newPending(String key, Long roomId, Long userId, Duration delay) {
        long id = sequence.incrementAndGet();
        ScheduledFuture<?> future = taskScheduler.schedule(
                () -> check(key, id, roomId, userId),
                Instant.now().plus(delay));
        return new Pending(id, future);
    }

    private void check(String key, long id, Long roomId, Long userId) {
        Pending current = pending.get(key);
        if (current == null || current.id() != id) {
            return; // 재연결로 취소되었거나 새 예약으로 교체됨
        }

        Optional<RoomSnapshot> snapshot = roomService.snapshot(roomId);
        if (snapshot.isEmpty() || !snapshot.get().participantIds().contains(userId)) {
            // 방이 이미 삭제됐거나 [나가기] 버튼으로 이미 퇴장 -> 정상 상황
            pending.remove(key, current);
            return;
        }

        RoomSnapshot room = snapshot.get();
        if (room.roomType().keepsSeatWhilePlaying() && room.status() == RoomStatus.PLAYING) {
            if (everyoneDisconnected(roomId, room.participantIds())) {
                log.info("진행 중인 방의 참가자 전원 연결 끊김 -> 방 정리. Room ID: {}", roomId);
                room.participantIds().forEach(participantId -> {
                    Pending removed = pending.remove(key(roomId, participantId));
                    if (removed != null) {
                        removed.future().cancel(false);
                    }
                    leave(roomId, participantId);
                });
                return;
            }
            // 게임이 끝날 때까지 자리 유지 -> 나중에 다시 확인
            // (그 사이 재연결로 취소됐다면 replace 실패 -> 새 예약도 취소해 연결된 사람을 내보내지 않음)
            Pending next = newPending(key, roomId, userId, recheck);
            if (!pending.replace(key, current, next)) {
                next.future().cancel(false);
            }
            return;
        }

        if (pending.remove(key, current)) {
            leave(roomId, userId);
        }
    }

    private boolean everyoneDisconnected(Long roomId, Set<Long> participantIds) {
        return participantIds.stream().allMatch(userId -> pending.containsKey(key(roomId, userId)));
    }

    private void leave(Long roomId, Long userId) {
        try {
            // 참가자 삭제·방장 위임·빈 방 삭제 + RoomChangedEvent (방송·게임 정리는 게임별 리스너가 담당)
            roomService.leave(roomId, userId);
            log.info("연결 끊김 자동 퇴장 - Room ID: {}, User ID: {}", roomId, userId);
        } catch (IllegalArgumentException e) {
            log.debug("자동 퇴장 생략 (이미 퇴장): Room ID: {}, User ID: {}", roomId, userId);
        }
    }

    private static String key(Long roomId, Long userId) {
        return roomId + ":" + userId;
    }
}
