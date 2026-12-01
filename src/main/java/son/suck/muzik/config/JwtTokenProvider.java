package son.suck.muzik.config;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.util.Date;
import java.util.Optional;

@Component
public class JwtTokenProvider {

    private final Key key;
    private final long expiration;
    private final JwtParser parser;

    public JwtTokenProvider(
            @Value("${jwt.secret}") String secretKey,
            @Value("${jwt.expiration}") long expiration) {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.expiration = expiration;
        this.parser = Jwts.parserBuilder().setSigningKey(key).build();
    }

    // 토큰 생성
    public String createToken(Long userId, String loginId) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + expiration);

        return Jwts.builder()
                .setSubject(loginId)
                .claim("userId", userId)
                .setIssuedAt(now)
                .setExpiration(expiryDate)
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    /**
     * 토큰을 한 번만 파싱해서 서명·만료를 검증하고 Claims를 돌려준다.
     * 유효하지 않으면 Optional.empty() (기존 validate + getLoginId + getUserId 3회 파싱을 1회로 통합)
     */
    public Optional<Claims> parseClaims(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(parser.parseClaimsJws(token).getBody());
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * 유효한 토큰이면 인증 주체(UserPrincipal)를 돌려준다.
     */
    public Optional<UserPrincipal> getPrincipal(String token) {
        return parseClaims(token)
                .map(claims -> new UserPrincipal(
                        claims.get("userId", Long.class),
                        claims.getSubject()));
    }

    /**
     * 슬라이딩 만료: 남은 유효시간이 전체의 절반 미만이면 재발급 대상
     * (예: 1시간 토큰 -> 30분 이상 지난 뒤 요청이 오면 새 토큰 발급)
     */
    public boolean shouldRenew(Claims claims) {
        long remaining = claims.getExpiration().getTime() - System.currentTimeMillis();
        return remaining < expiration / 2;
    }

    /**
     * "Bearer xxx" 형식에서 토큰만 추출
     */
    public static String stripBearer(String bearerToken) {
        if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
