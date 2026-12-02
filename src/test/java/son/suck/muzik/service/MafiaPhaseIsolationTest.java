package son.suck.muzik.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

/**
 * 단계 타이머의 장애 격리: 정산 중 어떤 예외가 나도 게임이 그 단계에서 멈추지 않는다.
 * (기존: 예외가 타이머 작업 밖으로 전파되어 다음 단계 예약 코드가 실행되지 않음)
 */
class MafiaPhaseIsolationTest {

    private static final long ROOM = 10L;

    private MafiaPlayService mafiaPlayService;
    private MafiaPhaseServiceImpl phaseService;
    private final List<Runnable> scheduled = new ArrayList<>();

    @BeforeEach
    void setUp() {
        ThreadPoolTaskScheduler scheduler = mock(ThreadPoolTaskScheduler.class);
        doAnswer(invocation -> {
            scheduled.add(invocation.getArgument(0));
            return mock(ScheduledFuture.class);
        }).when(scheduler).schedule(any(Runnable.class), any(Instant.class));

        mafiaPlayService = mock(MafiaPlayService.class);
        phaseService = new MafiaPhaseServiceImpl(scheduler, mafiaPlayService,
                mock(MafiaRoomService.class), mock(SimpMessagingTemplate.class));
    }

    private void runLatest() {
        scheduled.get(scheduled.size() - 1).run();
    }

    @Test
    @DisplayName("밤 결과 정산이 예외를 던져도 낮 단계가 예약된다")
    void nightCalculationFailureDoesNotStallGame() {
        given(mafiaPlayService.calculateNightResult(ROOM)).willThrow(new IllegalArgumentException("정산 실패"));
        phaseService.startNightPhase(ROOM, 4);

        assertThatCode(this::runLatest).doesNotThrowAnyException();

        assertThat(scheduled).as("밤 종료 작업 + 다음 낮 예약").hasSize(2);
        assertThat(phaseService.hasTimer(ROOM)).isTrue();
    }

    @Test
    @DisplayName("투표 결과 정산이 예외를 던져도 다음 밤이 예약된다")
    void voteCalculationFailureDoesNotStallGame() {
        given(mafiaPlayService.calculateDayResult(ROOM)).willThrow(new IllegalStateException("정산 실패"));
        phaseService.startVotingPhase(ROOM, 4);

        assertThatCode(this::runLatest).doesNotThrowAnyException();

        assertThat(scheduled).hasSize(2);
    }

    @Test
    @DisplayName("정산 결과 게임이 끝나면 다음 단계는 예약하지 않고 타이머를 멈춘다 (기존 동작 유지)")
    void gameEndStopsTimer() {
        given(mafiaPlayService.calculateNightResult(ROOM)).willReturn(true);
        phaseService.startNightPhase(ROOM, 4);

        runLatest();

        assertThat(scheduled).hasSize(1);
        assertThat(phaseService.hasTimer(ROOM)).isFalse();
    }
}
