package son.suck.muzik.config;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import son.suck.muzik.support.TestTokens;

import static org.assertj.core.api.Assertions.assertThat;

class JwtTokenProviderTest {

    private final JwtTokenProvider provider = TestTokens.provider();

    @Test
    @DisplayName("정상 토큰은 한 번의 파싱으로 userId와 loginId를 꺼낸다")
    void validToken() {
        String token = provider.createToken(7L, "user7");

        UserPrincipal principal = provider.getPrincipal(token).orElseThrow();

        assertThat(principal.getUserId()).isEqualTo(7L);
        assertThat(principal.getLoginId()).isEqualTo("user7");
    }

    @Test
    @DisplayName("서명이 변조된 토큰은 거부한다")
    void tamperedToken() {
        String token = provider.createToken(7L, "user7");
        String tampered = token.substring(0, token.length() - 2) + "xx";

        assertThat(provider.parseClaims(tampered)).isEmpty();
    }

    @Test
    @DisplayName("다른 키로 서명된 토큰은 거부한다")
    void tokenSignedWithOtherKey() {
        JwtTokenProvider attacker = new JwtTokenProvider(
                "YXR0YWNrZXItc2VjcmV0LWtleS1mb3ItZm9yZ2luZy10b2tlbnMtMzItYnl0ZXM=",
                TestTokens.ONE_HOUR);
        String forged = attacker.createToken(1L, "admin");

        assertThat(provider.parseClaims(forged)).isEmpty();
    }

    @Test
    @DisplayName("만료된 토큰은 거부한다")
    void expiredToken() {
        String expired = TestTokens.provider(-1_000L).createToken(7L, "user7");

        assertThat(provider.parseClaims(expired)).isEmpty();
    }

    @Test
    @DisplayName("토큰이 없거나 형식이 틀리면 예외 없이 빈 값")
    void missingOrMalformed() {
        assertThat(provider.parseClaims(null)).isEmpty();
        assertThat(provider.parseClaims("")).isEmpty();
        assertThat(provider.parseClaims("not-a-jwt")).isEmpty();
    }

    @Test
    @DisplayName("슬라이딩 만료: 갓 발급된 토큰은 재발급 대상이 아니다")
    void freshTokenIsNotRenewed() {
        Claims claims = provider.parseClaims(provider.createToken(7L, "user7")).orElseThrow();

        assertThat(provider.shouldRenew(claims)).isFalse();
    }

    @Test
    @DisplayName("슬라이딩 만료: 남은 시간이 절반(30분) 미만이면 재발급 대상")
    void halfExpiredTokenIsRenewed() {
        // 남은 시간 20분짜리 토큰 = 40분 전에 발급된 1시간 토큰과 같은 상태
        String oldToken = TestTokens.provider(20 * 60 * 1000L).createToken(7L, "user7");
        Claims claims = provider.parseClaims(oldToken).orElseThrow();

        assertThat(provider.shouldRenew(claims)).isTrue();
    }

    @Test
    @DisplayName("Bearer 접두사만 토큰으로 인정한다")
    void stripBearer() {
        assertThat(JwtTokenProvider.stripBearer("Bearer abc")).isEqualTo("abc");
        assertThat(JwtTokenProvider.stripBearer("abc")).isNull();
        assertThat(JwtTokenProvider.stripBearer(null)).isNull();
    }
}
