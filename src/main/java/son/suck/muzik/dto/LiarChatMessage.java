package son.suck.muzik.dto;

/**
 * 라이어 방 채팅 (/sub/room/{id}/chat).
 * type: SPEECH(설명 차례의 발언) / CHAT(토론 등 일반 채팅) / SYSTEM(안내)
 */
public record LiarChatMessage(String type, Long participantId, String nickname, String message) {

    public static LiarChatMessage system(String message) {
        return new LiarChatMessage("SYSTEM", null, null, message);
    }
}
