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
            boolean gameEnded = mafiaPlayService.calculateNightResult(roomId);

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

            boolean defenseNeeded =
                    mafiaPlayService.calculateDayResult(roomId);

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
            boolean gameEnded = mafiaPlayService.calculateDayResult(roomId);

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

    private void scheduleNextPhase(Long roomId, int seconds, Runnable task) {
        stopTimer(roomId);
        ScheduledFuture<?> future = taskScheduler.schedule(task, Instant.now().plusSeconds(seconds));
        roomTimers.put(roomId, future);
    }
}