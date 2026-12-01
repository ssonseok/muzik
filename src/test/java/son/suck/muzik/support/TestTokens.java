package son.suck.muzik.support;

import son.suck.muzik.config.JwtTokenProvider;

/**
 * 테스트용 JWT 발급 도우미. 테스트 전용 시크릿을 사용한다.
 */
public final class TestTokens {

    // Base64 인코딩된 테스트 전용 키 (32바이트 이상)
    public static final String SECRET =
            "dGVzdC1zZWNyZXQta2V5LWZvci1tdXppay1qd3QtdGVzdHMtMzItYnl0ZXMtbG9uZw==";

    public static final long ONE_HOUR = 3_600_000L;

    private TestTokens() {
    }

    /** 운영과 동일한 1시간짜리 토큰 발급기 */
    public static JwtTokenProvider provider() {
        return new JwtTokenProvider(SECRET, ONE_HOUR);
    }

    /** 유효시간을 지정한 토큰 발급기 (만료·재발급 테스트용) */
    public static JwtTokenProvider provider(long expirationMillis) {
        return new JwtTokenProvider(SECRET, expirationMillis);
    }

    public static String bearer(String token) {
        return "Bearer " + token;
    }
}
