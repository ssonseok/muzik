package son.suck.muzik.dto;

/**
 * 라이어 방 참가자 (모두에게 방송되는 값). 역할은 절대 담지 않는다 — 각자의 카드는 개인 큐로만 보낸다.
 */
public record LiarParticipantResponse(Long participantId, Long userId, String nickname, boolean host, boolean left) {
}
