package son.suck.muzik.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * REST API 전역 예외 처리
 *
 * [기존 문제]
 * - 서비스의 검증 실패("방이 가득 찼습니다." 등)가 전부 500 Internal Server Error 로 응답
 * - 응답 본문이 Spring 기본 오류 JSON 이라 화면 alert 에 {"timestamp":...,"status":500,...} 가 그대로 노출
 * - 사용자 실수와 실제 서버 장애가 같은 500 이라 로그·모니터링에서 구분 불가
 *
 * [규칙]
 * - IllegalArgumentException -> 400 : 잘못된 요청 (없는 방/유저, 잘못된 값)
 * - IllegalStateException    -> 409 : 지금 상태에서 할 수 없는 요청 (정원 초과, 이미 시작, 방장 아님 등)
 * - 입력값 검증(@Valid) 실패  -> 400 : 첫 번째 필드 오류 메시지
 * - Spring MVC 표준 예외      -> 각자의 상태 코드 유지 (404 정적 리소스, 405 등)
 * - 그 외 예상 못 한 예외     -> 500 : 내부 메시지는 숨기고 서버 로그에 스택 기록
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(IllegalArgumentException e) {
        log.info("잘못된 요청: {}", e.getMessage());
        return error(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleConflict(IllegalStateException e) {
        log.info("현재 상태에서 불가능한 요청: {}", e.getMessage());
        return error(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        log.error("처리되지 않은 예외", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요.");
    }

    /** @Valid 실패: 첫 번째 필드의 검증 메시지를 그대로 전달 (예: "아이디는 4자 이상이어야 합니다.") */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fieldError -> fieldError.getDefaultMessage())
                .orElse("입력값이 올바르지 않습니다.");
        return new ResponseEntity<>(body(status, message), headers, status);
    }

    /** Spring MVC 표준 예외(404, 405, 본문 파싱 실패 등)도 같은 형식으로 응답 */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex,
                                                             @Nullable Object body,
                                                             HttpHeaders headers,
                                                             HttpStatusCode statusCode,
                                                             WebRequest request) {
        String message = (body instanceof ProblemDetail detail && detail.getDetail() != null)
                ? detail.getDetail()
                : "요청을 처리할 수 없습니다.";
        return new ResponseEntity<>(body(statusCode, message), headers, statusCode);
    }

    private static ResponseEntity<ErrorResponse> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(body(status, message));
    }

    private static ErrorResponse body(HttpStatusCode status, String message) {
        HttpStatus resolved = HttpStatus.resolve(status.value());
        String code = (resolved != null) ? resolved.name() : String.valueOf(status.value());
        return new ErrorResponse(status.value(), code, message);
    }
}
