package son.suck.muzik.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 예전 주소 호환: login/signup/gameMenu 는 index.html 에 끼워 넣는 "조각"이라 static/fragments/ 로 옮겼다.
 * 북마크하거나 주소창에 직접 입력한 옛 주소(/login.html 등)는 index.html 이 해당 화면을 띄우도록 돌려보낸다.
 * (조각을 직접 열면 charset·CSS 가 없어 한글이 깨졌음)
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController("/login.html", "/index.html?page=login");
        registry.addRedirectViewController("/signup.html", "/index.html?page=signup");
        // 로그인 상태면 index.html 이 게임 메뉴를 바로 띄움 (비로그인이면 메인 화면)
        registry.addRedirectViewController("/gameMenu.html", "/index.html");
    }
}
