package son.suck.muzik.config;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Optional;

@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** 슬라이딩 만료로 재발급된 토큰을 담는 응답 헤더 (프론트 config.js 가 읽어서 교체) */
    public static final String NEW_TOKEN_HEADER = "X-New-Token";

    private final JwtTokenProvider jwtTokenProvider;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String token = JwtTokenProvider.stripBearer(request.getHeader("Authorization"));

        // 토큰을 한 번만 파싱하여 검증 + 사용자 정보 추출
        Optional<Claims> claims = jwtTokenProvider.parseClaims(token);

        claims.ifPresent(c -> {
            Long userId = c.get("userId", Long.class);
            String loginId = c.getSubject();

            UserPrincipal principal = new UserPrincipal(userId, loginId);
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(principal, null, Collections.emptyList())
            );

            // 사이트를 사용 중인 동안에는 만료가 계속 연장되도록 새 토큰 발급
            if (jwtTokenProvider.shouldRenew(c)) {
                response.setHeader(NEW_TOKEN_HEADER, jwtTokenProvider.createToken(userId, loginId));
            }
        });

        filterChain.doFilter(request, response);
    }
}
