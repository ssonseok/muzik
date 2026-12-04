package son.suck.muzik.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.security.SecureRandom;
import java.util.Random;

@Configuration
public class LiarGameConfig {

    /** 라이어 역할·제시어·설명 순서 뽑기 (테스트에서는 시드를 고정한 Random 으로 바꿔 끼운다) */
    @Bean
    public Random liarRandom() {
        return new SecureRandom();
    }
}
