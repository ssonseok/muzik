package son.suck.muzik.dto;

/** 채팅 전송 (보낸 사람은 세션의 userId 로 정한다 - 클라이언트가 보낸 값은 쓰지 않음) */
public record LiarChatRequest(String message) {
}
