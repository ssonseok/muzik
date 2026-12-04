package son.suck.muzik.dto;

import son.suck.muzik.domain.LiarCard;
import son.suck.muzik.domain.LiarMode;
import son.suck.muzik.domain.LiarPhase;

import java.util.List;

/**
 * 내 시점의 현재 게임 상태 (GET /api/liar/rooms/{id}/game). 방에 들어오거나 새로고침했을 때 화면 복원용.
 * 내 카드만 담기고 다른 사람의 역할은 담기지 않는다.
 */
public record LiarGameView(boolean playing, LiarMode mode, LiarPhase phase, int round,
                           long endsAt, long serverNow,
                           Long speakerId, List<LiarPhaseMessage.Speaker> order,
                           Long myParticipantId, LiarCard myCard,
                           List<Long> removedParticipantIds, boolean canGuess, Long myVote) {

    public static LiarGameView notPlaying() {
        return new LiarGameView(false, null, null, 0, 0, System.currentTimeMillis(),
                null, List.of(), null, null, List.of(), false, null);
    }
}
