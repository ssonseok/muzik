package son.suck.muzik;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import son.suck.muzik.service.LiarGameService;
import son.suck.muzik.service.MafiaPhaseService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실제 스프링 컨텍스트(H2)가 뜨는지.
 *
 * 다른 테스트들은 필요한 빈만 골라 띄우고 타이머(ThreadPoolTaskScheduler)도 가짜로 바꾸기 때문에
 * "실제 앱에서 같은 타입의 빈이 여럿이라 주입이 안 되는" 문제를 잡지 못한다.
 * (라이어 엔진이 ThreadPoolTaskScheduler 를 파라미터 이름 scheduler 로 받아 서버가 시작되지 않았던 문제)
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:boot;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ApplicationContextBootTest {

    @Autowired
    LiarGameService liarGameService;
    @Autowired
    MafiaPhaseService mafiaPhaseService;

    @Test
    @DisplayName("전체 앱 컨텍스트가 뜨고, 타이머를 쓰는 게임 서비스들이 주입된다")
    void contextLoads() {
        assertThat(liarGameService).isNotNull();
        assertThat(mafiaPhaseService).isNotNull();
    }
}
