package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.validator.internal.util.stereotypes.Lazy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.GamePhase;
import son.suck.muzik.domain.GameRoom;
import son.suck.muzik.dto.MafiaStartEventDto;
import son.suck.muzik.repository.GameRoomRepository;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class MafiaPhaseServiceImpl implements MafiaPhaseService {

    private final ThreadPoolTaskScheduler taskScheduler;
    private final ConcurrentHashMap<Long, ScheduledFuture<?>> roomTimers = new ConcurrentHashMap<>();

    private final MafiaPlayService mafiaPlayService;
    private final MafiaRoomService mafiaRoomService;
    private final SimpMessagingTemplate messagingTemplate;

    @EventListener
    public void handleGameStarted(MafiaStartEventDto event) {
        changePhaseAndBroadcast(
                event.getRoomId(),
                GamePhase.WAITING
        );

        scheduleNextPhase(
                event.getRoomId(),
                10,
                () -> startNightPhase(
                        event.getRoomId(),
                        event.getTotalPlayers()
                )
        );
    }

    private void changePhaseAndBroadcast(Long roomId, GamePhase phase) {
        mafiaRoomService.updateRoomPhase(roomId, phase);

        messagingTemplate.convertAndSend(
                "/sub/room/" + roomId + "/phase",
                Map.of("phase", phase)
        );
    }

    @Override
    public void startNightPhase(Long roomId, int participantCount) {
        changePhaseAndBroadcast(roomId, GamePhase.NIGHT);

        scheduleNextPhase(roomId, 30, () -> {
            boolean gameEnded = safely(roomId, "밤 결과 정산", () -> mafiaPlayService.calculateNightResult(roomId));

            if (gameEnded) {
                stopTimer(roomId);
                return;
            }

            scheduleNextPhase(
                    roomId,
                    3,
                    () -> startDayPhase(roomId, participantCount)
            );
        });
    }

    @Override
    public void startDayPhase(Long roomId, int participantCount) {
        changePhaseAndBroadcast(roomId, GamePhase.DAY);
        int duration = 30 + (participantCount * 5);

        scheduleNextPhase(roomId, duration, () -> {
            scheduleNextPhase(
                    roomId,
                    3,
                    () -> startVotingPhase(roomId, participantCount)
            );
        });
    }

    @Override
    public void startVotingPhase(Long roomId, int participantCount) {

        changePhaseAndBroadcast(roomId, GamePhase.VOTE);

        int duration = 15 + (participantCount * 2);

        scheduleNextPhase(roomId, duration, () -> {

            boolean defenseNeeded = safely(roomId, "투표 결과 정산", () -> mafiaPlayService.calculateDayResult(roomId));

            if (defenseNeeded) {
                scheduleNextPhase(
                        roomId,
                        3,
                        () -> startDefensePhase(roomId, participantCount)
                );

            } else {
                scheduleNextPhase(
                        roomId,
                        3,
                        () -> startNightPhase(roomId, participantCount)
                );
            }
        });
    }

    @Override
    public void startDefensePhase(Long roomId, int participantCount) {
        changePhaseAndBroadcast(roomId, GamePhase.DEFENSE);
        int duration = 15;

        scheduleNextPhase(roomId, duration, () -> {
            boolean gameEnded = safely(roomId, "최후 변론 결과 정산", () -> mafiaPlayService.calculateDayResult(roomId));

            if (gameEnded) {
                stopTimer(roomId);
                return;
            }

            scheduleNextPhase(
                    roomId,
                    3,
                    () -> startNightPhase(roomId, participantCount)
            );
        });
    }

    @Override
    public void stopTimer(Long roomId) {
        ScheduledFuture<?> future = roomTimers.remove(roomId);
        if (future != null) {
            future.cancel(true);
        }
    }

    /** 해당 방에 예약된 단계 타이머가 있는지 (테스트·모니터링용) */
    boolean hasTimer(Long roomId) {
        return roomTimers.containsKey(roomId);
    }

    /**
     * 정산 중 예외를 격리한다. 실패한 정산은 "결과 없음"으로 보고 게임은 다음 단계로 계속 진행한다.
     * 기존: 예외가 타이머 작업 밖으로 전파되어 다음 단계 예약 코드가 실행되지 않았고, 게임이 그 단계에서 영원히 멈췄다
     *       (예: 밤에 지목된 참가자가 나가 정산 중 조회 실패).
     */
    private boolean safely(Long roomId, String step, BooleanSupplier calculation) {
        try {
            return calculation.getAsBoolean();
        } catch (Exception e) {
            log.error("방 [{}] {} 실패 - 결과 없이 다음 단계로 진행", roomId, step, e);
            return false;
        }
    }

    private void scheduleNextPhase(Long roomId, int seconds, Runnable task) {
        stopTimer(roomId);
        Runnable logged = () -> {
            try {
                task.run();
            } catch (Exception e) {
                log.error("방 [{}] 단계 진행 작업 실패", roomId, e);
            }
        };
        ScheduledFuture<?> future = taskScheduler.schedule(logged, Instant.now().plusSeconds(seconds));
        roomTimers.put(roomId, future);
    }
}