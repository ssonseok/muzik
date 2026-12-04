package son.suck.muzik.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import son.suck.muzik.config.JwtTokenProvider;
import son.suck.muzik.config.SecurityConfig;
import son.suck.muzik.controller.GameRoomController;
import son.suck.muzik.controller.MafiaRoomController;
import son.suck.muzik.controller.UserController;
import son.suck.muzik.service.GameRoomService;
import son.suck.muzik.service.MafiaRoomService;
import son.suck.muzik.service.UserService;
import son.suck.muzik.service.UserStatsService;
import son.suck.muzik.support.TestTokens;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 전역 예외 처리: 서비스 예외가 500 이 아니라 의미 있는 상태 코드 + 사용자용 메시지로 응답되는지
 * (기존: 전부 500 + Spring 기본 오류 JSON -> 화면 alert 에 {"timestamp":...} 노출)
 */
@WebMvcTest(
        controllers = {GameRoomController.class, MafiaRoomController.class, UserController.class},
        properties = {"jwt.secret=" + TestTokens.SECRET, "jwt.expiration=3600000"}
)
@Import({SecurityConfig.class, JwtTokenProvider.class})
class GlobalExceptionHandlerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    GameRoomService gameRoomService;
    @MockitoBean
    MafiaRoomService mafiaRoomService;
    @MockitoBean
    UserService userService;
    @MockitoBean
    UserStatsService userStatsService;

    private final String token = TestTokens.bearer(TestTokens.provider().createToken(7L, "user7"));

    @Test
    @DisplayName("지금 상태에서 불가능한 요청(IllegalStateException) -> 409 + 메시지")
    void illegalStateIsConflict() throws Exception {
        willThrow(new IllegalStateException("방이 가득 찼습니다."))
                .given(mafiaRoomService).joinRoom(eq(1L), anyLong());

        mvc.perform(post("/api/mafia/rooms/1/join").header("Authorization", token))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.message").value("방이 가득 찼습니다."));
    }

    @Test
    @DisplayName("잘못된 요청(IllegalArgumentException) -> 400 + 메시지")
    void illegalArgumentIsBadRequest() throws Exception {
        willThrow(new IllegalArgumentException("존재하지 않는 방입니다."))
                .given(gameRoomService).enterRoom(eq(999L), anyLong());

        mvc.perform(post("/api/rooms/999/enter").header("Authorization", token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value("존재하지 않는 방입니다."));
    }

    @Test
    @DisplayName("예상 못 한 예외 -> 500, 내부 메시지는 응답에 노출하지 않음")
    void unexpectedIsHidden() throws Exception {
        given(gameRoomService.getWaitingRooms()).willThrow(new NullPointerException("secret internal detail"));

        mvc.perform(get("/api/rooms").header("Authorization", token))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value(containsString("서버 오류")))
                .andExpect(content().string(not(containsString("secret internal detail"))));
    }

    @Test
    @DisplayName("로그인 실패 -> 400 + 메시지 (기존 컨트롤러 try/catch 대신 공통 처리)")
    void loginFailure() throws Exception {
        given(userService.login(any())).willThrow(new IllegalArgumentException("아이디 또는 비밀번호가 올바르지 않습니다."));

        mvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"a\",\"password\":\"b\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("아이디 또는 비밀번호가 올바르지 않습니다."));
    }

    @Test
    @DisplayName("입력값 검증 실패(@Valid) -> 400 + 필드 메시지")
    void validationFailure() throws Exception {
        mvc.perform(post("/api/users/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"a\",\"password\":\"b\",\"nickname\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("닉네임을 입력해주세요."));
    }

    @Test
    @DisplayName("본문이 JSON 이 아니면 500 이 아니라 400")
    void malformedBody() throws Exception {
        mvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("지원하지 않는 HTTP 메서드는 500 이 아니라 405 (Spring 표준 예외 상태 유지)")
    void methodNotAllowed() throws Exception {
        mvc.perform(put("/api/rooms").header("Authorization", token))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }
}
