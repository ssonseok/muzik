package son.suck.muzik.repository;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import son.suck.muzik.domain.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 집계 테이블의 원자적 증가 (INSERT ... ON DUPLICATE KEY UPDATE)
 *
 * 동시성 검증을 위해 테스트 트랜잭션을 쓰지 않고(NOT_SUPPORTED) 스레드마다 실제로 커밋한다.
 * 데이터는 테스트가 끝나면 지운다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:stats;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class StatsIncrementTest {

    @Autowired
    EntityManager em;
    @Autowired
    PlatformTransactionManager transactionManager;
    @Autowired
    UserGameStatsRepository userGameStatsRepository;
    @Autowired
    MafiaRoleStatsRepository roleStatsRepository;
    @Autowired
    UsersRepository usersRepository;
    @Autowired
    MuzikUserStatsRepository userStatsRepository;
    @Autowired
    MuzikGenreStatsRepository genreStatsRepository;

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void cleanUp() {
        tx().executeWithoutResult(s -> {
            em.createQuery("delete from UserGameStats").executeUpdate();
            em.createQuery("delete from MafiaRoleStats").executeUpdate();
            em.createQuery("delete from MuzikUserStats").executeUpdate();
            em.createQuery("delete from MuzikGenreStats").executeUpdate();
            em.createQuery("delete from UserStatus").executeUpdate();
            em.createQuery("delete from Users").executeUpdate();
        });
    }

    @Test
    @DisplayName("첫 판이면 행을 만들고, 이후에는 기존 행에 더한다")
    void createThenAdd() {
        Long userId = newUser("a");

        tx().executeWithoutResult(s -> userGameStatsRepository.increment(userId, "mafia", 1, 0));   // 승
        tx().executeWithoutResult(s -> userGameStatsRepository.increment(userId, "mafia", 0, 1));   // 탈주 패
        tx().executeWithoutResult(s -> userGameStatsRepository.increment(userId, "muzik", 1, 0));   // 다른 게임은 별도 행

        UserGameStats mafia = userGameStatsRepository.findByUserIdAndGameType(userId, RoomType.mafia).orElseThrow();
        assertThat(mafia.getPlays()).isEqualTo(2);
        assertThat(mafia.getWins()).isEqualTo(1);
        assertThat(mafia.getLeaves()).isEqualTo(1);
        assertThat(userGameStatsRepository.findByUserIdAndGameType(userId, RoomType.muzik).orElseThrow().getPlays()).isEqualTo(1);
    }

    @Test
    @DisplayName("직업별 통계도 같은 방식 (유저 × 직업 행)")
    void roleStats() {
        Long userId = newUser("b");

        tx().executeWithoutResult(s -> roleStatsRepository.increment(userId, "MAFIA", 1, 1));
        tx().executeWithoutResult(s -> roleStatsRepository.increment(userId, "MAFIA", 0, 0));
        tx().executeWithoutResult(s -> roleStatsRepository.increment(userId, "POLICE", 1, 0));

        List<MafiaRoleStats> stats = roleStatsRepository.findByUserId(userId);
        MafiaRoleStats mafia = stats.stream().filter(r -> r.getRole() == Mafia_Role.MAFIA).findFirst().orElseThrow();
        assertThat(stats).hasSize(2);
        assertThat(mafia.getPlays()).isEqualTo(2);
        assertThat(mafia.getWins()).isEqualTo(1);
        assertThat(mafia.getSurvived()).isEqualTo(1);
    }

    @Test
    @DisplayName("[동시성] 같은 유저의 판 20개가 동시에 끝나도(각자 트랜잭션) 판수·승수가 정확히 20")
    void concurrentIncrementsAreNotLost() throws Exception {
        Long userId = newUser("c");
        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                tx().executeWithoutResult(s -> userGameStatsRepository.increment(userId, "mafia", 1, 0));
                return null;
            }));
        }
        ready.await();
        go.countDown();   // 20개 스레드 동시 출발
        for (Future<?> f : results) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        UserGameStats stats = userGameStatsRepository.findByUserIdAndGameType(userId, RoomType.mafia).orElseThrow();
        assertThat(stats.getPlays()).as("증가가 하나도 사라지지 않음").isEqualTo(threads);
        assertThat(stats.getWins()).isEqualTo(threads);
    }

    @Test
    @DisplayName("노래 퀴즈 통계: 점수·맞힌 곡·출제 곡은 더하고, 최고점은 큰 값만 남는다 / 장르별은 유저 × 장르 행")
    void muzikStats() {
        Long userId = newUser("d");

        tx().executeWithoutResult(s -> userStatsRepository.increment(userId, 70, 7, 10));
        tx().executeWithoutResult(s -> userStatsRepository.increment(userId, 40, 4, 10));   // 최고점보다 낮은 판
        tx().executeWithoutResult(s -> genreStatsRepository.increment(userId, "발라드", 7, 10));
        tx().executeWithoutResult(s -> genreStatsRepository.increment(userId, "발라드", 4, 10));
        tx().executeWithoutResult(s -> genreStatsRepository.increment(userId, "K-POP", 1, 20));

        MuzikUserStats stats = userStatsRepository.findByUserId(userId).orElseThrow();
        assertThat(stats.getTotalScore()).isEqualTo(110);
        assertThat(stats.getBestScore()).as("70 다음 40 -> 70 유지").isEqualTo(70);
        assertThat(stats.getCorrectCount()).isEqualTo(11);
        assertThat(stats.getMusicCount()).isEqualTo(20);

        List<MuzikGenreStats> genres = genreStatsRepository.findByUserId(userId);
        MuzikGenreStats ballad = genres.stream().filter(g -> g.getGenre().equals("발라드")).findFirst().orElseThrow();
        assertThat(genres).hasSize(2);
        assertThat(ballad.getPlays()).isEqualTo(2);
        assertThat(ballad.getCorrectCount()).isEqualTo(11);
        assertThat(ballad.getMusicCount()).isEqualTo(20);
    }

    @Test
    @DisplayName("[동시성] 점수가 다른 판 20개가 동시에 끝나도 총점은 합계, 최고점은 그중 최댓값")
    void concurrentMuzikStats() throws Exception {
        Long userId = newUser("e");
        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();

        for (int i = 1; i <= threads; i++) {
            int score = i * 10;   // 10, 20, ... 200
            results.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                tx().executeWithoutResult(s -> userStatsRepository.increment(userId, score, score / 10, 20));
                return null;
            }));
        }
        ready.await();
        go.countDown();
        for (Future<?> f : results) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        MuzikUserStats stats = userStatsRepository.findByUserId(userId).orElseThrow();
        assertThat(stats.getTotalScore()).as("10 + 20 + ... + 200").isEqualTo(2100);
        assertThat(stats.getBestScore()).isEqualTo(200);
        assertThat(stats.getCorrectCount()).isEqualTo(210);
        assertThat(stats.getMusicCount()).isEqualTo(400);
    }

    private Long newUser(String name) {
        return tx().execute(s -> {
            Users user = Users.builder().loginId(name).password("pw").nickname(name).build();
            user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.ONLINE).build());
            em.persist(user);
            return user.getId();
        });
    }
}
