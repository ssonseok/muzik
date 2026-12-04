package son.suck.muzik.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import son.suck.muzik.domain.RoomType;
import son.suck.muzik.repository.LiarRoomConfigRepository;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 방 삭제 시 라이어 게임 정리 (트랜잭션 밖에서는 즉시, 안에서는 커밋 후 - AfterCommit) */
class LiarRoomEventListenerTest {

    private final LiarGameService gameService = mock(LiarGameService.class);
    private final LiarRoomConfigRepository configRepository = mock(LiarRoomConfigRepository.class);
    private final LiarRoomEventListener listener = new LiarRoomEventListener(
            mock(LiarRoomService.class), gameService, configRepository, mock(SimpMessageSendingOperations.class));

    @Test
    @DisplayName("방이 삭제되면 설정을 지우고 진행 중 게임의 타이머·메모리를 정리한다")
    void roomDeletedClosesGame() {
        listener.onRoomChanged(new RoomChangedEvent(7L, RoomType.liar, RoomChangedEvent.Change.LEFT, true, 1L, "a", true));

        verify(configRepository).deleteById(7L);
        verify(gameService).closeGame(7L);
        verify(gameService, never()).handleParticipantLeft(any(), any());
    }

    @Test
    @DisplayName("다른 게임의 방 이벤트는 무시한다")
    void ignoresOtherGames() {
        listener.onRoomChanged(new RoomChangedEvent(7L, RoomType.mafia, RoomChangedEvent.Change.LEFT, true, 1L, "a", true));

        verifyNoInteractions(gameService, configRepository);
    }
}
