package son.suck.muzik.service;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.UserStatsResponseDto;
import son.suck.muzik.dto.LiarStatsResponseDto;
import son.suck.muzik.dto.MafiaStatsResponseDto;
import son.suck.muzik.repository.LiarRoleStatsRepository;
import son.suck.muzik.repository.MafiaRoleStatsRepository;
import son.suck.muzik.repository.MuzikGenreStatsRepository;
import son.suck.muzik.repository.MuzikUserStatsRepository;
import son.suck.muzik.repository.UserGameStatsRepository;

import static org.assertj.core.api.Assertions.assertThat;

/** 내 정보(노래 퀴즈) 조회: 누적 통계 테이블 값을 API 응답으로 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:userstats;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(UserStatsService.class)
class UserStatsServiceTest {

    @Autowired
    EntityManager em;
    @Autowired
    UserStatsService service;
    @Autowired
    UserGameStatsRepository gameStatsRepository;
    @Autowired
    MuzikUserStatsRepository userStatsRepository;
    @Autowired
    MuzikGenreStatsRepository genreStatsRepository;
    @Autowired
    MafiaRoleStatsRepository roleStatsRepository;
    @Autowired
    LiarRoleStatsRepository liarRoleStatsRepository;

    @Test
    @DisplayName("판수·1위 횟수·승률·최고점·정답률·장르별 정답률 (정답률 = 맞힌 곡 / 출제 곡)")
    void aggregatesFromStatsTables() {
        Long userId = newUser("a");
        // 3판: 1위 1회, 점수 70/40/90 -> 총 맞힌 곡 20 / 출제 30 (장르 두 개)
        gameStatsRepository.increment(userId, "muzik", 1, 0);
        gameStatsRepository.increment(userId, "muzik", 0, 0);
        gameStatsRepository.increment(userId, "muzik", 0, 0);
        userStatsRepository.increment(userId, 70, 7, 10);
        userStatsRepository.increment(userId, 40, 4, 10);
        userStatsRepository.increment(userId, 90, 9, 10);
        genreStatsRepository.increment(userId, "발라드", 7, 10);
        genreStatsRepository.increment(userId, "발라드", 4, 10);
        genreStatsRepository.increment(userId, "K-POP", 9, 10);
        em.flush();
        em.clear();

        UserStatsResponseDto stats = service.getMuzikStats(userId);

        assertThat(stats.getTotalGames()).isEqualTo(3);
        assertThat(stats.getWinCount()).isEqualTo(1);
        assertThat(stats.getWinRate()).isEqualTo(33.3);
        assertThat(stats.getMaxScore()).isEqualTo(90);
        assertThat(stats.getCorrectCount()).isEqualTo(20);
        assertThat(stats.getMusicCount()).isEqualTo(30);
        assertThat(stats.getAccuracy()).isEqualTo(66.7);

        assertThat(stats.getGenres()).extracting("genre", "plays", "correctCount", "musicCount", "accuracy")
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("발라드", 2, 11, 20, 55.0),   // 판수 많은 순
                        org.assertj.core.groups.Tuple.tuple("K-POP", 1, 9, 10, 90.0));
    }

    @Test
    @DisplayName("기록이 없는 유저는 0과 빈 목록, 정답률은 null (0%로 보이지 않게)")
    void noRecords() {
        UserStatsResponseDto stats = service.getMuzikStats(newUser("none"));

        assertThat(stats.getTotalGames()).isZero();
        assertThat(stats.getWinRate()).isZero();
        assertThat(stats.getMaxScore()).isZero();
        assertThat(stats.getAccuracy()).isNull();
        assertThat(stats.getGenres()).isEmpty();
    }

    @Test
    @DisplayName("옛 기록만 있는 유저(출제 곡 수를 모름)는 판수·최고점은 나오고 정답률은 null")
    void legacyOnlyUser() {
        Long userId = newUser("legacy");
        gameStatsRepository.increment(userId, "muzik", 1, 0);
        userStatsRepository.increment(userId, 50, 0, 0);
        genreStatsRepository.increment(userId, "발라드", 0, 0);
        em.flush();
        em.clear();

        UserStatsResponseDto stats = service.getMuzikStats(userId);

        assertThat(stats.getTotalGames()).isEqualTo(1);
        assertThat(stats.getWinRate()).isEqualTo(100.0);
        assertThat(stats.getMaxScore()).isEqualTo(50);
        assertThat(stats.getAccuracy()).isNull();
        assertThat(stats.getGenres()).hasSize(1);
        assertThat(stats.getGenres().get(0).getAccuracy()).isNull();
    }

    @Test
    @DisplayName("마피아: 판수·승수·탈주 + 직업 5개 항상 포함, 안 해본 직업은 승률 null")
    void mafiaStats() {
        Long userId = newUser("m");
        gameStatsRepository.increment(userId, "mafia", 1, 0);
        gameStatsRepository.increment(userId, "mafia", 0, 1);   // 탈주 패
        gameStatsRepository.increment(userId, "mafia", 1, 0);
        roleStatsRepository.increment(userId, "MAFIA", 1, 1);
        roleStatsRepository.increment(userId, "MAFIA", 0, 0);
        roleStatsRepository.increment(userId, "POLICE", 1, 0);
        em.flush();
        em.clear();

        MafiaStatsResponseDto stats = service.getMafiaStats(userId);

        assertThat(stats.getTotalGames()).isEqualTo(3);
        assertThat(stats.getWinCount()).isEqualTo(2);
        assertThat(stats.getWinRate()).isEqualTo(66.7);
        assertThat(stats.getLeaves()).isEqualTo(1);
        assertThat(stats.getRoles()).extracting("role", "plays", "wins", "survived", "winRate")
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("MAFIA", 2, 1, 1, 50.0),
                        org.assertj.core.groups.Tuple.tuple("POLICE", 1, 1, 0, 100.0),
                        org.assertj.core.groups.Tuple.tuple("DOCTOR", 0, 0, 0, null),
                        org.assertj.core.groups.Tuple.tuple("CITIZEN", 0, 0, 0, null),
                        org.assertj.core.groups.Tuple.tuple("SOLDIER", 0, 0, 0, null));
    }

    @Test
    @DisplayName("마피아 기록이 없어도 직업 5개가 빈 값으로 나온다")
    void mafiaNoRecords() {
        MafiaStatsResponseDto stats = service.getMafiaStats(newUser("m0"));

        assertThat(stats.getTotalGames()).isZero();
        assertThat(stats.getRoles()).hasSize(5).allMatch(r -> r.getPlays() == 0 && r.getWinRate() == null);
    }

    @Test
    @DisplayName("라이어: 판수·승수·탈주 + 모드 3개의 역할 칸이 항상 포함 (바보 모드의 라이어는 '바보'), 안 해본 칸은 승률 null")
    void liarStats() {
        Long userId = newUser("l");
        gameStatsRepository.increment(userId, "liar", 1, 0);
        gameStatsRepository.increment(userId, "liar", 0, 1);
        gameStatsRepository.increment(userId, "liar", 1, 0);
        liarRoleStatsRepository.increment(userId, "NORMAL", "LIAR", 1);
        liarRoleStatsRepository.increment(userId, "NORMAL", "LIAR", 0);
        liarRoleStatsRepository.increment(userId, "FOOL", "LIAR", 1);
        liarRoleStatsRepository.increment(userId, "SPY", "SPY", 0);
        em.flush();
        em.clear();

        LiarStatsResponseDto stats = service.getLiarStats(userId);

        assertThat(stats.getTotalGames()).isEqualTo(3);
        assertThat(stats.getWinCount()).isEqualTo(2);
        assertThat(stats.getWinRate()).isEqualTo(66.7);
        assertThat(stats.getLeaves()).isEqualTo(1);
        assertThat(stats.getModes()).extracting("mode").containsExactly("NORMAL", "FOOL", "SPY");

        LiarStatsResponseDto.ModeStat normal = stats.getModes().get(0);
        assertThat(normal.getRoles()).extracting("roleName", "plays", "wins", "winRate")
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("라이어", 2, 1, 50.0),
                        org.assertj.core.groups.Tuple.tuple("시민", 0, 0, null));
        assertThat(stats.getModes().get(1).getRoles()).extracting("roleName").containsExactly("바보", "시민");
        assertThat(stats.getModes().get(1).getRoles().get(0).getWinRate()).isEqualTo(100.0);
        assertThat(stats.getModes().get(2).getRoles()).extracting("roleName").containsExactly("라이어", "스파이", "시민");
    }

    @Test
    @DisplayName("라이어 기록이 없어도 모든 칸이 빈 값으로 나온다")
    void liarNoRecords() {
        LiarStatsResponseDto stats = service.getLiarStats(newUser("l0"));

        assertThat(stats.getTotalGames()).isZero();
        assertThat(stats.getModes()).hasSize(3);
        assertThat(stats.getModes()).allSatisfy(mode ->
                assertThat(mode.getRoles()).allMatch(r -> r.getPlays() == 0 && r.getWinRate() == null));
    }

    private Long newUser(String name) {
        Users user = Users.builder().loginId(name).password("pw").nickname(name).build();
        user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.ONLINE).build());
        em.persist(user);
        return user.getId();
    }
}
