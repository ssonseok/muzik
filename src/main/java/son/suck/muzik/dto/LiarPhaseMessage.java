package son.suck.muzik.dto;

import son.suck.muzik.domain.LiarPhase;

import java.util.List;

/**
 * 단계 변경 방송 (/sub/room/{id}/liar, type = PHASE).
 * endsAt 은 서버 시각(epoch ms) 기준 단계 종료 시각, serverNow 는 보낸 시각 — 클라이언트는 두 값의 차이로
 * 남은 시간을 계산해서 사람마다 시계가 달라도, 새로고침해도 카운트다운이 맞게 보인다.
 */
public record LiarPhaseMessage(String type, LiarPhase phase, int round, long endsAt, long serverNow,
                               Long speakerId, String speakerNickname, List<Speaker> order) {

    public record Speaker(Long participantId, String nickname) {
    }

    public static LiarPhaseMessage of(LiarPhase phase, int round, long endsAt, long serverNow,
                                      Long speakerId, String speakerNickname, List<Speaker> order) {
        return new LiarPhaseMessage("PHASE", phase, round, endsAt, serverNow, speakerId, speakerNickname, order);
    }
}
