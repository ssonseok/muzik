package son.suck.muzik.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.TaskScheduler;
import son.suck.muzik.domain.RoomStatus;
import son.suck.muzik.domain.RoomType;
import son.suck.muzik.service.RoomService.RoomSnapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

/**
 * 연결 끊김 -> 유예 후 자동 퇴장 (모든 게임 공통)
 * 실제 시간을 기다리지 않도록 예약된 작업을 캡처해서 직접 실행한다.
 */
class RoomLeaveSchedulerTest {

    private static final long ROOM = 10L;
    private static final long USER = 7L;
    private static final long OTHER = 8L;

    private RoomService roomService;
    private RoomLeaveScheduler scheduler;

    private final List<Runnable> scheduledTasks = new ArrayList<>();
    private final List<ScheduledFuture<?>> futures = new ArrayList<>();

    @BeforeEach
    void setUp() {
        TaskScheduler taskScheduler = mock(TaskScheduler.class);
        given(taskScheduler.schedule(any(Runnable.class), any(Instant.class))).willAnswer(invocation -> {
            scheduledTasks.add(invocation.getArgument(0));
            ScheduledFuture<?> future = mock(ScheduledFuture.class);
            futures.add(future);
            return future;
        });

        roomService = mock(RoomService.class);
        scheduler = new RoomLeaveScheduler(taskScheduler, roomService, Duration.ofSeconds(5), Duration.ofSeconds(30));
    }

    private void room(RoomType type, RoomStatus status, Long... participants) {
        given(roomService.snapshot(ROOM)).willReturn(Optional.of(new RoomSnapshot(type, status, Set.of(participants))));
    }

    /** 예약된 작업이 시간이 되어 실행되는 상황 */
    private void runScheduled(int index) {
        scheduledTasks.get(index).run();
    }

    // ===== 공통 =====

    @Test
    @DisplayName("끊긴 뒤 돌아오지 않으면 유예 시간 후 퇴장 (즉시 퇴장하지 않음)")
    void leavesAfterGrace() {
        room(RoomType.muzik, RoomStatus.WAITING, USER, OTHER);
        scheduler.scheduleLeave(ROOM, USER);
        verify(roomService, never()).leave(any(), any());

        runScheduled(0);

        verify(roomService).leave(ROOM, USER);
    }

    @Test
    @DisplayName("새로고침: 유예 시간 안에 다시 연결되면 퇴장 취소")
    void reconnectCancelsLeave() {
        room(RoomType.mafia, RoomStatus.WAITING, USER, OTHER);
        scheduler.scheduleLeave(ROOM, USER);

        scheduler.cancelLeave(ROOM, USER);
        verify(futures.get(0)).cancel(false);

        runScheduled(0); // 취소가 늦어 작업이 이미 실행 대기 중이었더라도
        verify(roomService, never()).leave(any(), any());
    }

    @Test
    @DisplayName("다른 방 재연결은 이 방의 퇴장 예약에 영향 없음")
    void cancelIsPerRoom() {
        room(RoomType.muzik, RoomStatus.WAITING, USER, OTHER);
        scheduler.scheduleLeave(ROOM, USER);

        scheduler.cancelLeave(99L, USER);
        runScheduled(0);

        verify(roomService).leave(ROOM, USER);
    }

    @Test
    @DisplayName("같은 사용자·방이 다시 예약되면 이전 예약은 무효, 퇴장은 한 번만")
    void rescheduleReplacesPrevious() {
        room(RoomType.muzik, RoomStatus.WAITING, USER, OTHER);
        scheduler.scheduleLeave(ROOM, USER);
        scheduler.scheduleLeave(ROOM, USER);
        verify(futures.get(0)).cancel(false);

        runScheduled(0);
        runScheduled(1);

        verify(roomService, times(1)).leave(ROOM, USER);
    }

    @Test
    @DisplayName("[나가기] 버튼으로 이미 퇴장했으면 아무것도 하지 않음")
    void alreadyLeftIsIgnored() {
        room(RoomType.mafia, RoomStatus.WAITING, OTHER);
        scheduler.scheduleLeave(ROOM, USER);

        runScheduled(0);

        verify(roomService, never()).leave(any(), any());
    }

    @Test
    @DisplayName("방이 이미 삭제됐으면 아무것도 하지 않음")
    void roomGoneIsIgnored() {
        given(roomService.snapshot(ROOM)).willReturn(Optional.empty());
        scheduler.scheduleLeave(ROOM, USER);

        runScheduled(0);

        verify(roomService, never()).leave(any(), any());
    }

    @Test
    @DisplayName("확인과 퇴장 사이에 먼저 나가버린 경우의 예외는 조용히 무시")
    void raceWithManualLeave() {
        room(RoomType.muzik, RoomStatus.WAITING, USER);
        willThrow(new IllegalArgumentException("해당 방의 참여자가 아닙니다.")).given(roomService).leave(ROOM, USER);
        scheduler.scheduleLeave(ROOM, USER);

        assertThatCode(() -> runScheduled(0)).doesNotThrowAnyException();
    }

    // ===== 게임 중 =====

    @Test
    @DisplayName("[마피아] 대기실에서 끊기면 퇴장 (기존: 끊김 처리가 없어 유령 참가자)")
    void mafiaWaitingLeaves() {
        room(RoomType.mafia, RoomStatus.WAITING, USER, OTHER);
        scheduler.scheduleLeave(ROOM, USER);

        runScheduled(0);

        verify(roomService).leave(ROOM, USER);
    }

    @Test
    @DisplayName("[마피아] 게임 중 끊기면 자리 유지 -> 게임이 끝난 뒤에도 안 돌아오면 그때 퇴장")
    void mafiaPlayingKeepsSeatUntilGameEnds() {
        room(RoomType.mafia, RoomStatus.PLAYING, USER, OTHER);
        scheduler.scheduleLeave(ROOM, USER);

        runScheduled(0);
        verify(roomService, never()).leave(any(), any());
        assertThat(scheduledTasks).as("30초 뒤 다시 확인 예약").hasSize(2);

        room(RoomType.mafia, RoomStatus.END, USER, OTHER);
        runScheduled(1);

        verify(roomService).leave(ROOM, USER);
    }

    @Test
    @DisplayName("[마피아] 게임 중 끊겼다가 돌아오면 게임이 끝나도 퇴장시키지 않음")
    void mafiaPlayingReturnKeepsPlayer() {
        room(RoomType.mafia, RoomStatus.PLAYING, USER, OTHER);
        scheduler.scheduleLeave(ROOM, USER);
        runScheduled(0); // 재확인 예약

        scheduler.cancelLeave(ROOM, USER); // 새로고침으로 복귀
        room(RoomType.mafia, RoomStatus.END, USER, OTHER);
        runScheduled(1);

        verify(roomService, never()).leave(any(), any());
    }

    @Test
    @DisplayName("[마피아] 게임 중 전원이 끊기면 즉시 모두 퇴장 -> 방 삭제로 타이머 정리 (끝없는 밤·낮 반복 방지)")
    void mafiaPlayingEveryoneGoneClosesRoom() {
        room(RoomType.mafia, RoomStatus.PLAYING, USER, OTHER);
        scheduler.scheduleLeave(ROOM, USER);
        scheduler.scheduleLeave(ROOM, OTHER);

        runScheduled(0);

        verify(roomService).leave(ROOM, USER);
        verify(roomService).leave(ROOM, OTHER);

        runScheduled(1); // OTHER 의 예약은 이미 처리됨 -> 중복 퇴장 없음
        verify(roomService, times(1)).leave(ROOM, OTHER);
    }

    @Test
    @DisplayName("[노래퀴즈] 게임 중에도 끊기면 퇴장 (개인 점수 게임이라 자리 유지 안 함)")
    void muzikPlayingLeaves() {
        room(RoomType.muzik, RoomStatus.PLAYING, USER, OTHER);
        scheduler.scheduleLeave(ROOM, USER);

        runScheduled(0);

        verify(roomService).leave(ROOM, USER);
    }
}
