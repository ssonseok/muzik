package son.suck.muzik.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import son.suck.muzik.controller.UserController;
import son.suck.muzik.service.UserService;
import son.suck.muzik.service.UserStatsService;
import son.suck.muzik.support.TestTokens;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 조각 화면(login/signup/gameMenu)을 직접 열 때 깨지던 문제:
 * 옛 주소는 index.html 로 돌려보내고, index.html 이 불러오는 조각은 /fragments/ 에서 로그인 없이 받을 수 있어야 한다.
 */
@WebMvcTest(
        controllers = UserController.class,
        properties = {"jwt.secret=" + TestTokens.SECRET, "jwt.expiration=3600000"}
)
@Import({SecurityConfig.class, JwtTokenProvider.class, WebMvcConfig.class})
class LegacyPageRedirectTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    UserService userService;
    @MockitoBean
    UserStatsService userStatsService;

    @Test
    @DisplayName("/login.html 직접 접속 -> index.html?page=login 으로 이동 (로그인 없이)")
    void loginRedirect() throws Exception {
        mvc.perform(get("/login.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/index.html?page=login"));
    }

    @Test
    @DisplayName("/signup.html 직접 접속 -> index.html?page=signup")
    void signupRedirect() throws Exception {
        mvc.perform(get("/signup.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/index.html?page=signup"));
    }

    @Test
    @DisplayName("/gameMenu.html 직접 접속 -> index.html")
    void gameMenuRedirect() throws Exception {
        mvc.perform(get("/gameMenu.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/index.html"));
    }

    @Test
    @DisplayName("index.html 이 불러오는 조각은 로그인 없이 받을 수 있음")
    void fragmentsArePublic() throws Exception {
        for (String page : new String[]{"login", "signup", "gameMenu"}) {
            mvc.perform(get("/fragments/" + page + ".html"))
                    .andExpect(status().isOk());
        }
    }
}
