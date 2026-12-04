package son.suck.muzik.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import son.suck.muzik.dto.LoginRequestDto;
import son.suck.muzik.dto.LoginResponseDto;
import son.suck.muzik.dto.LiarStatsResponseDto;
import son.suck.muzik.dto.MafiaStatsResponseDto;
import son.suck.muzik.dto.SignupRequestDto;
import son.suck.muzik.dto.UserStatsResponseDto;
import son.suck.muzik.service.UserService;
import son.suck.muzik.service.UserStatsService;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final UserStatsService userStatsService;

    /**
     * 1. 회원가입 API
     * POST http://localhost:8080/api/users/signup
     */
    @PostMapping("/signup")
    public ResponseEntity<String> signup(@Valid @RequestBody SignupRequestDto request) {
        // 중복 아이디 등 실패는 GlobalExceptionHandler 가 400 으로 응답
        userService.signup(request);
        return ResponseEntity.ok("회원가입이 완료되었습니다.");
    }

    /**
     * 2. 로그인 API
     * POST http://localhost:8080/api/users/login
     */
    @PostMapping("/login")
    public ResponseEntity<LoginResponseDto> login(@Valid @RequestBody LoginRequestDto request) {
        // 아이디/비밀번호 불일치는 GlobalExceptionHandler 가 400 으로 응답
        return ResponseEntity.ok(userService.login(request));
    }

    @GetMapping("/{userId}/stats")
    public ResponseEntity<UserStatsResponseDto> getUserStats(@PathVariable("userId") Long userId) {
        return ResponseEntity.ok(userStatsService.getMuzikStats(userId));
    }

    @GetMapping("/{userId}/liar-stats")
    public ResponseEntity<LiarStatsResponseDto> getLiarStats(@PathVariable("userId") Long userId) {
        return ResponseEntity.ok(userStatsService.getLiarStats(userId));
    }

    @GetMapping("/{userId}/mafia-stats")
    public ResponseEntity<MafiaStatsResponseDto> getMafiaStats(@PathVariable("userId") Long userId) {
        return ResponseEntity.ok(userStatsService.getMafiaStats(userId));
    }

    /**
     * 3. 로그아웃 API (접속 상태 OFFLINE 처리)
     * POST http://localhost:8080/api/users/logout
     */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal(expression = "userId") Long userId) {
        userService.logout(userId);
        return ResponseEntity.ok().build();
    }
}