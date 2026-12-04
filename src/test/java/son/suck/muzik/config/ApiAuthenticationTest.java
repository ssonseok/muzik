package son.suck.muzik.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import son.suck.muzik.controller.FriendController;
import son.suck.muzik.controller.GameRoomController;
import son.suck.muzik.controller.MafiaPlayController;
import son.suck.muzik.controller.UserController;
import son.suck.muzik.dto.LoginResponseDto;
import son.suck.muzik.service.FriendService;
import son.suck.muzik.service.GameRoomService;
import son.suck.muzik.service.MafiaPlayService;
import son.suck.muzik.service.UserService;
import son.suck.muzik.service.UserStatsService;
import son.suck.muzik.support.TestTokens;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * REST API 인증/인가 테스트 (DB 없이 웹 계층 + Spring Security 만 띄움)
 * 토큰의 사용자 = userId 7
 */
@WebMvcTest(
        controllers = {GameRoomController.class, FriendController.class,
                UserController.class, MafiaPlayController.class},
        properties = {"jwt.secret=" + TestTokens.SECRET, "jwt.expiration=3600000"}
)
@Import({SecurityConfig.class, JwtTokenProvider.class})
class ApiAuthenticationTest {

    private static final long ME = 7L;
    private static final long VICTIM = 99L;

    @Autowired
    MockMvc mvc;

    @MockitoBean
    GameRoomService gameRoomService;
    @MockitoBean
    SimpMessageSendingOperations messagingTemplate;
    @MockitoBean
    FriendService friendService;
    @MockitoBean
    UserService userService;
    @MockitoBean
    UserStatsService userStatsService;
    @MockitoBean
    MafiaPlayService mafiaPlayService;

    private final String myToken = TestTokens.bearer(TestTokens.provider().createToken(ME, "user7"));

    // ===== 1. 토큰 검증 =====

    @Test
    @DisplayName("토큰 없이 보호된 API 호출 -> 401")
    void noToken() throws Exception {
        mvc.perform(get("/api/rooms"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("변조된 토큰 -> 401")
    void invalidToken() throws Exception {
        mvc.perform(get("/api/rooms").header("Authorization", myToken + "x"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("만료된 토큰 -> 401")
    void expiredToken() throws Exception {
        String expired = TestTokens.provider(-1_000L).createToken(ME, "user7");

        mvc.perform(get("/api/rooms").header("Authorization", TestTokens.bearer(expired)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("정상 토큰 -> 200")
    void validToken() throws Exception {
        mvc.perform(get("/api/rooms").header("Authorization", myToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("회원가입·로그인은 토큰 없이 호출 가능")
    void loginIsPublic() throws Exception {
        given(userService.login(any())).willReturn(new LoginResponseDto("t", ME, "nick"));

        mvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"user7\",\"password\":\"pw\"}"))
                .andExpect(status().isOk());
    }

    // ===== 2. 사용자 위조 차단 (?userId= / hostUserId 무시) =====

    @Test
    @DisplayName("방 입장: ?userId=99 를 붙여도 토큰 주인(7)으로 처리")
    void enterRoomIgnoresUserIdParam() throws Exception {
        mvc.perform(post("/api/rooms/1/enter").param("userId", String.valueOf(VICTIM))
                        .header("Authorization", myToken))
                .andExpect(status().isOk());

        verify(gameRoomService).enterRoom(1L, ME);
        verify(gameRoomService, never()).enterRoom(1L, VICTIM);
    }

    @Test
    @DisplayName("방 퇴장: 남의 userId로 강제 퇴장시킬 수 없음")
    void leaveRoomIgnoresUserIdParam() throws Exception {
        mvc.perform(post("/api/rooms/1/leave").param("userId", String.valueOf(VICTIM))
                        .header("Authorization", myToken))
                .andExpect(status().isOk());

        verify(gameRoomService).leaveRoom(1L, ME);
        verify(gameRoomService, never()).leaveRoom(1L, VICTIM);
    }

    @Test
    @DisplayName("방 생성: 바디의 hostUserId 를 무시하고 토큰 주인이 방장")
    void createRoomIgnoresHostUserId() throws Exception {
        mvc.perform(post("/api/rooms")
                        .header("Authorization", myToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hostUserId\":99,\"roomName\":\"r\",\"maxPlayers\":4}"))
                .andExpect(status().isOk());

        verify(gameRoomService).createRoom(any(), eq(ME));
        verify(gameRoomService, never()).createRoom(any(), eq(VICTIM));
    }

    @Test
    @DisplayName("친구 목록: 남의 친구 목록을 조회할 수 없음")
    void friendListIgnoresUserIdParam() throws Exception {
        mvc.perform(get("/api/friends").param("userId", String.valueOf(VICTIM))
                        .header("Authorization", myToken))
                .andExpect(status().isOk());

        verify(friendService).getMyFriendList(ME);
        verify(friendService, never()).getMyFriendList(VICTIM);
    }

    @Test
    @DisplayName("친구 수락: 남의 이름으로 수락할 수 없음")
    void acceptFriendIgnoresUserIdParam() throws Exception {
        mvc.perform(patch("/api/friends/accept/5").param("userId", String.valueOf(VICTIM))
                        .header("Authorization", myToken))
                .andExpect(status().isOk());

        verify(friendService).acceptFriendRequest(ME, 5L);
        verify(friendService, never()).acceptFriendRequest(eq(VICTIM), anyLong());
    }

    @Test
    @DisplayName("마피아 강제 정산 API는 삭제되어 호출 불가")
    void calculateApiRemoved() throws Exception {
        mvc.perform(post("/api/mafia/night/calculate/1").header("Authorization", myToken))
                .andExpect(status().is4xxClientError());
        mvc.perform(post("/api/mafia/day/calculate/1").header("Authorization", myToken))
                .andExpect(status().is4xxClientError());

        verify(mafiaPlayService, never()).calculateNightResult(any());
        verify(mafiaPlayService, never()).calculateDayResult(any());
    }

    // ===== 3. 슬라이딩 만료 / 로그아웃 =====

    @Test
    @DisplayName("남은 시간이 절반 미만인 토큰 -> X-New-Token 으로 새 토큰 발급")
    void renewsHalfExpiredToken() throws Exception {
        String oldToken = TestTokens.provider(20 * 60 * 1000L).createToken(ME, "user7");

        MvcResult result = mvc.perform(get("/api/rooms").header("Authorization", TestTokens.bearer(oldToken)))
                .andExpect(status().isOk())
                .andExpect(header().exists(JwtAuthenticationFilter.NEW_TOKEN_HEADER))
                .andReturn();

        String newToken = result.getResponse().getHeader(JwtAuthenticationFilter.NEW_TOKEN_HEADER);
        UserPrincipal principal = TestTokens.provider().getPrincipal(newToken).orElseThrow();
        assertThat(principal.getUserId()).isEqualTo(ME);
    }

    @Test
    @DisplayName("갓 발급된 토큰 -> 재발급하지 않음")
    void doesNotRenewFreshToken() throws Exception {
        mvc.perform(get("/api/rooms").header("Authorization", myToken))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(JwtAuthenticationFilter.NEW_TOKEN_HEADER));
    }

    @Test
    @DisplayName("로그아웃은 토큰 주인의 접속 상태만 변경")
    void logout() throws Exception {
        mvc.perform(post("/api/users/logout").header("Authorization", myToken))
                .andExpect(status().isOk());

        verify(userService).logout(ME);
    }
}
