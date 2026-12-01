package son.suck.muzik.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import son.suck.muzik.config.JwtTokenProvider;
import son.suck.muzik.domain.UserOnlineStatus;
import son.suck.muzik.domain.UserStatus;
import son.suck.muzik.domain.Users;
import son.suck.muzik.dto.LoginRequestDto;
import son.suck.muzik.dto.SignupRequestDto;
import son.suck.muzik.repository.GameHistoryResultRepository;
import son.suck.muzik.repository.UserStatusRepository;
import son.suck.muzik.repository.UsersRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 비밀번호 BCrypt 적용 및 평문 비밀번호 무중단 마이그레이션 테스트
 */
class UserServiceImplTest {

    private UsersRepository usersRepository;
    private PasswordEncoder passwordEncoder;
    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        usersRepository = mock(UsersRepository.class);
        JwtTokenProvider jwtTokenProvider = mock(JwtTokenProvider.class);
        given(jwtTokenProvider.createToken(any(), any())).willReturn("token");

        passwordEncoder = new BCryptPasswordEncoder();
        userService = new UserServiceImpl(
                usersRepository,
                mock(GameHistoryResultRepository.class),
                jwtTokenProvider,
                mock(UserStatusRepository.class),
                passwordEncoder
        );
    }

    private Users userWithPassword(String storedPassword) {
        Users user = Users.builder()
                .loginId("user7")
                .password(storedPassword)
                .nickname("nick")
                .build();
        user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.OFFLINE).build());
        given(usersRepository.findByLoginId("user7")).willReturn(Optional.of(user));
        return user;
    }

    @Test
    @DisplayName("회원가입 시 비밀번호는 평문이 아닌 BCrypt 해시로 저장")
    void signupStoresBcryptHash() {
        userService.signup(new SignupRequestDto("user7", "pw1234", "nick"));

        ArgumentCaptor<Users> saved = ArgumentCaptor.forClass(Users.class);
        verify(usersRepository).save(saved.capture());

        String stored = saved.getValue().getPassword();
        assertThat(stored).isNotEqualTo("pw1234").startsWith("$2");
        assertThat(passwordEncoder.matches("pw1234", stored)).isTrue();
    }

    @Test
    @DisplayName("BCrypt 계정: 올바른 비밀번호로 로그인 성공")
    void loginWithBcryptHash() {
        userWithPassword(passwordEncoder.encode("pw1234"));

        assertThat(userService.login(new LoginRequestDto("user7", "pw1234")).getToken())
                .isEqualTo("token");
    }

    @Test
    @DisplayName("BCrypt 계정: 틀린 비밀번호는 거부")
    void loginWithWrongPassword() {
        userWithPassword(passwordEncoder.encode("pw1234"));

        assertThatThrownBy(() -> userService.login(new LoginRequestDto("user7", "wrong")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("기존 평문 계정: 로그인 성공 순간 BCrypt로 재저장 (무중단 마이그레이션)")
    void legacyPlaintextIsMigratedOnLogin() {
        Users user = userWithPassword("pw1234"); // 예전 방식으로 저장된 평문

        userService.login(new LoginRequestDto("user7", "pw1234"));

        assertThat(user.getPassword()).isNotEqualTo("pw1234").startsWith("$2");
        assertThat(passwordEncoder.matches("pw1234", user.getPassword())).isTrue();

        // 이후 로그인은 해시로 검증
        assertThat(userService.login(new LoginRequestDto("user7", "pw1234")).getToken())
                .isEqualTo("token");
    }

    @Test
    @DisplayName("기존 평문 계정: 틀린 비밀번호면 거부하고 마이그레이션하지 않음")
    void legacyPlaintextWrongPasswordIsNotMigrated() {
        Users user = userWithPassword("pw1234");

        assertThatThrownBy(() -> userService.login(new LoginRequestDto("user7", "wrong")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(user.getPassword()).isEqualTo("pw1234");
    }

    @Test
    @DisplayName("BCrypt 해시 문자열 자체를 비밀번호로 입력해도 로그인 불가")
    void hashItselfIsNotAPassword() {
        String hash = passwordEncoder.encode("pw1234");
        userWithPassword(hash);

        assertThatThrownBy(() -> userService.login(new LoginRequestDto("user7", hash)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
