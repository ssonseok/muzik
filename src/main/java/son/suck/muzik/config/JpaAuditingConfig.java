package son.suck.muzik.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * JPA Auditing 설정 분리
 * (메인 클래스에 두면 @WebMvcTest 같은 슬라이스 테스트가 JPA 없이 뜨지 못함)
 */
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {
}
