package son.suck.muzik.exception;

/**
 * 모든 API 오류의 공통 응답 형식
 * 예) {"status":409,"code":"CONFLICT","message":"방이 가득 찼습니다."}
 * 화면은 message 를 그대로 사용자에게 보여준다 (config.js readErrorMessage).
 */
public record ErrorResponse(int status, String code, String message) {
}
