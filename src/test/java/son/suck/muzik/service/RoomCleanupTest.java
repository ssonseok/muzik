package son.suck.muzik.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import son.suck.muzik.domain.RoomType;
import son.suck.muzik.dto.MafiaStartEventDto;
import son.suck.muzik.service.RoomChangedEvent.Change;

import java.time.Instant;
import java.util.concurrent.ScheduledFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 게임 도중 방이 삭제되면 메모리에 남은 게임(타이머·투표·문제 목록)을 정리하는지
 *
 * 기존 문제: 모두 나가 방이 삭제돼도
 * - 마피아 단계 타이머가 없는 방을 대상으로 밤->낮->투표를 계속 실행 (실행마다 오류)
 * - 노래퀴즈 진행 중 게임이 메모리에 계속 남음
 */
class RoomCleanupTest {

    private static final long ROOM = 10L;

    private MafiaPhaseServiceImpl phaseService;
    private MafiaPlayService mafiaPlayService;
    private ScheduledFuture<?> timer;
    private MafiaRoomEventListener mafiaListener;

    @BeforeEach
    void setUp() {
        ThreadPoolTaskScheduler scheduler = mock(ThreadPoolTaskScheduler.class);
        timer = mock(ScheduledFuture.class);
        doReturn(timer).when(scheduler).schedule(any(Runnable.class), any(Instant.class));

        mafiaPlayService = mock(MafiaPlayService.class);
        MafiaRoomService mafiaRoomService = mock(MafiaRoomService.class);
        phaseService = new MafiaPhaseServiceImpl(scheduler, mafiaPlayService, mafiaRoomService, mock(SimpMessagingTemplate.class));
        mafiaListener = new MafiaRoomEventListener(mafiaRoomService, phaseService, mafiaPlayService, mock(SimpMessagingTemplate.class));
    }

    @Test
    @DisplayName("[마피아] 게임 중 방이 삭제되면 단계 타이머 중지 + 투표·밤 행동 기록 정리")
    void mafiaRoomDeletedStopsTimer() {
        phaseService.handleGameStarted(new MafiaStartEventDto(ROOM, 4));
        assertThat(phaseService.hasTimer(ROOM)).isTrue();

        mafiaListener.onRoomChanged(new RoomChangedEvent(ROOM, RoomType.mafia, Change.LEFT, true));

        assertThat(phaseService.hasTimer(ROOM)).isFalse();
        verify(timer).cancel(true);
        verify(mafiaPlayService).resetGameData(ROOM);
    }

    @Test
    @DisplayName("[마피아] 방이 남아 있으면(한 명만 퇴장) 게임은 계속 진행")
    void mafiaRoomStillAliveKeepsTimer() {
        phaseService.handleGameStarted(new MafiaStartEventDto(ROOM, 4));

        mafiaListener.onRoomChanged(new RoomChangedEvent(ROOM, RoomType.mafia, Change.LEFT, false));

        assertThat(phaseService.hasTimer(ROOM)).isTrue();
        verify(timer, never()).cancel(anyBoolean());
        verify(mafiaPlayService, never()).resetGameData(any());
    }

    @Test
    @DisplayName("[마피아] 다른 게임(노래퀴즈) 방 삭제는 마피아 타이머에 영향 없음")
    void otherGameIgnored() {
        phaseService.handleGameStarted(new MafiaStartEventDto(ROOM, 4));

        mafiaListener.onRoomChanged(new RoomChangedEvent(ROOM, RoomType.muzik, Change.LEFT, true));

        assertThat(phaseService.hasTimer(ROOM)).isTrue();
    }

    @Test
    @DisplayName("[노래퀴즈] 방이 삭제되면 진행 중 게임 정리")
    void muzikRoomDeletedClosesGame() {
        GamePlayService gamePlayService = mock(GamePlayService.class);
        MuzikRoomEventListener listener = new MuzikRoomEventListener(
                mock(GameRoomService.class), gamePlayService, mock(SimpMessagingTemplate.class));

        listener.onRoomChanged(new RoomChangedEvent(ROOM, RoomType.muzik, Change.LEFT, false));
        verify(gamePlayService, never()).closeGame(any());

        listener.onRoomChanged(new RoomChangedEvent(ROOM, RoomType.muzik, Change.LEFT, true));
        verify(gamePlayService).closeGame(ROOM);
    }
}
