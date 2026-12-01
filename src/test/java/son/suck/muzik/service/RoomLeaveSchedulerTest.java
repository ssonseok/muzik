package son.suck.muzik.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.scheduling.TaskScheduler;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * 연결 끊김 -> 유예 후 자동 퇴장 (새로고침 시 재입장하면 취소)
 * 실제 시간을 기다리지 않도록 예약된 작업을 캡처해서 직접 실행한다.
 */
class RoomLeaveSchedulerTest {

    private static final long ROOM = 10L;
    private static final long USER = 7L;

    private GameRoomService gameRoomService;
    private SimpMessageSendingOperations messagingTemplate;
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

        gameRoomService = mock(GameRoomService.class);
        messagingTemplate = mock(SimpMessageSendingOperations.class);
        scheduler = new RoomLeaveScheduler(taskScheduler, gameRoomService, messagingTemplate, Duration.ofSeconds(5));
    }

    /** 유예 시간이 지나 예약 작업이 실행되는 상황 */
    private void runScheduled(int index) {
        scheduledTasks.get(index).run();
    }

    @Test
    @DisplayName("끊긴 뒤 돌아오지 않으면 유예 시간 후 퇴장 + 방에 알림 (로비 갱신은 퇴장 이벤트가 담당)")
    void leavesAfterGrace() {
        scheduler.scheduleLeave(ROOM, USER, "nick");
        verify(gameRoomService, never()).leaveRoom(any(), any()); // 즉시 퇴장하지 않음

        runScheduled(0);

        verify(gameRoomService).leaveRoom(ROOM, USER);
        verify(messagingTemplate).convertAndSend(eq("/topic/rooms/" + ROOM), any(Object.class));
        verify(messagingTemplate, never()).convertAndSend(eq("/topic/lobby"), any(Object.class));
    }

    @Test
    @DisplayName("새로고침: 유예 시간 안에 재입장하면 퇴장 취소")
    void reenterCancelsLeave() {
        scheduler.scheduleLeave(ROOM, USER, "nick");

        scheduler.cancelLeave(ROOM, USER); // ENTER 도착
        verify(futures.get(0)).cancel(false);

        runScheduled(0); // 취소가 늦어 작업이 이미 실행 대기 중이었더라도
        verify(gameRoomService, never()).leaveRoom(any(), any());
    }

    @Test
    @DisplayName("다른 방 재입장은 이 방의 퇴장 예약에 영향 없음")
    void cancelIsPerRoom() {
        scheduler.scheduleLeave(ROOM, USER, "nick");

        scheduler.cancelLeave(99L, USER);
        runScheduled(0);

        verify(gameRoomService).leaveRoom(ROOM, USER);
    }

    @Test
    @DisplayName("같은 사용자·방이 다시 예약되면 이전 예약은 무효, 퇴장은 한 번만")
    void rescheduleReplacesPrevious() {
        scheduler.scheduleLeave(ROOM, USER, "nick");
        scheduler.scheduleLeave(ROOM, USER, "nick");
        verify(futures.get(0)).cancel(false);

        runScheduled(0);
        runScheduled(1);

        verify(gameRoomService, times(1)).leaveRoom(ROOM, USER);
    }

    @Test
    @DisplayName("[나가기] 버튼으로 이미 퇴장한 경우 예외 없이 조용히 종료 (기존: 중복 leaveRoom 예외)")
    void alreadyLeftIsIgnored() {
        willThrow(new IllegalArgumentException("해당 방의 참여자가 아닙니다."))
                .given(gameRoomService).leaveRoom(ROOM, USER);
        scheduler.scheduleLeave(ROOM, USER, "nick");

        assertThatCode(() -> runScheduled(0)).doesNotThrowAnyException();
        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    @DisplayName("마지막 사람이 나가 방이 삭제되면 방 알림 없이 조용히 종료")
    void lastLeaverDeletesRoomQuietly() {
        given(gameRoomService.getRoomDetail(ROOM)).willThrow(new IllegalArgumentException("존재하지 않는 방"));
        scheduler.scheduleLeave(ROOM, USER, "nick");

        assertThatCode(() -> runScheduled(0)).doesNotThrowAnyException();
        verify(gameRoomService).leaveRoom(ROOM, USER);
        verify(messagingTemplate, never()).convertAndSend(eq("/topic/rooms/" + ROOM), any(Object.class));
    }
}
