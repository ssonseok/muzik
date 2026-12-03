package son.suck.muzik.repository;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import son.suck.muzik.domain.*;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * docs/migration/muzik-legacy-records.sql 을 실제로 실행해 본다 (운영 DB 에 검증 안 된 SQL 을 돌리지 않기 위해).
 * 배포 후 새 판으로 이미 생긴 통계 행이 있는 상황에서 옛 기록이 "더해지는지"까지 확인한다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:legacy;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MuzikLegacyMigrationTest {

    @Autowired
    EntityManager em;
    @Autowired
    PlatformTransactionManager transactionManager;
    @Autowired
    DataSource dataSource;
    @Autowired
    UserGameStatsRepository userGameStatsRepository;
    @Autowired
    MuzikUserStatsRepository muzikUserStatsRepository;
    @Autowired
    MuzikGenreStatsRepository genreStatsRepository;

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void cleanUp() {
        tx().executeWithoutResult(s -> {
            for (String entity : List.of("MuzikPlayerResult", "MuzikRecordDetail", "GameRecordPlayer", "GameRecord",
                    "UserGameStats", "MuzikUserStats", "MuzikGenreStats", "GameHistoryResult", "GameHistory",
                    "UserStatus", "Users")) {
                em.createQuery("delete from " + entity).executeUpdate();
            }
        });
    }

    @Test
    @DisplayName("옛 기록 이관: 판·승패(동점 공동 1위, 0점 승리 아님)·순위 재계산, 통계는 기존 행에 더하고 정답률 분모에는 넣지 않는다")
    void migratesLegacyRecords() throws Exception {
        Long a = newUser("a");
        Long b = newUser("b");
        Long c = newUser("c");

        // 배포 후 새 코드로 a 가 이미 한 판 함 (1위, 30점, 3/5곡)
        tx().executeWithoutResult(s -> {
            userGameStatsRepository.increment(a, "muzik", 1, 0);
            muzikUserStatsRepository.increment(a, 30, 3, 5);
        });

        // 옛 기록: 발라드 a 50 / b 50 / c 0 (옛 순위 1, 2, 3), K-POP a 0 / b 0, 참가자 없는 판 1개
        tx().executeWithoutResult(s -> {
            legacyGame("발라드", Map.of(a, 50, b, 50, c, 0));
            legacyGame("K-POP", Map.of(a, 0, b, 0));
            em.persist(GameHistory.builder().playGenre("발라드").build());
        });

        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new EncodedResource(
                    new FileSystemResource("docs/migration/muzik-legacy-records.sql"), StandardCharsets.UTF_8));
        }

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM game_record WHERE game_type = 'muzik' AND room_id IS NULL", Integer.class))
                .as("참가자 없는 옛 판은 제외").isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'game_record' AND column_name = 'legacy_history_id'",
                Integer.class)).as("임시 컬럼 제거").isZero();

        // 판별 결과: (장르, 유저) -> 결과/순위/점수/맞힌 곡
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT d.genre, p.user_id, p.result, m.ranking, m.score, m.correct_count, d.music_count
                FROM game_record_player p
                JOIN muzik_player_result m ON m.record_player_id = p.record_player_id
                JOIN muzik_record_detail d ON d.record_id = p.record_id
                """);
        assertThat(rows).hasSize(5);
        assertRow(rows, "발라드", a, "WIN", 1, 50, 5);
        assertRow(rows, "발라드", b, "WIN", 1, 50, 5);     // 옛 데이터는 2위였지만 동점이므로 공동 1위
        assertRow(rows, "발라드", c, "LOSE", 3, 0, 0);
        assertRow(rows, "K-POP", a, "LOSE", 1, 0, 0);      // 0점 공동 1위는 승리 아님
        assertThat(rows).allMatch(r -> ((Number) r.get("music_count")).intValue() == 0);

        // 누적 통계: 기존 행 + 옛 기록
        UserGameStats aGames = userGameStatsRepository.findByUserIdAndGameType(a, RoomType.muzik).orElseThrow();
        assertThat(aGames.getPlays()).isEqualTo(3);
        assertThat(aGames.getWins()).isEqualTo(2);
        assertThat(userGameStatsRepository.findByUserIdAndGameType(c, RoomType.muzik).orElseThrow().getWins()).isZero();

        MuzikUserStats aStats = muzikUserStatsRepository.findByUserId(a).orElseThrow();
        assertThat(aStats.getTotalScore()).isEqualTo(80);
        assertThat(aStats.getBestScore()).isEqualTo(50);
        assertThat(aStats.getCorrectCount()).as("정답률은 새 기록만 (옛 판은 출제 곡 수를 모름)").isEqualTo(3);
        assertThat(aStats.getMusicCount()).isEqualTo(5);

        List<MuzikGenreStats> bGenres = genreStatsRepository.findByUserId(b);
        assertThat(bGenres).hasSize(2).allMatch(g -> g.getPlays() == 1 && g.getMusicCount() == 0);
    }

    private void assertRow(List<Map<String, Object>> rows, String genre, Long userId,
                           String result, int ranking, int score, int correct) {
        Map<String, Object> row = rows.stream()
                .filter(r -> genre.equals(r.get("genre")) && userId.equals(((Number) r.get("user_id")).longValue()))
                .findFirst().orElseThrow();
        assertThat(row.get("result")).isEqualTo(result);
        assertThat(((Number) row.get("ranking")).intValue()).isEqualTo(ranking);
        assertThat(((Number) row.get("score")).intValue()).isEqualTo(score);
        assertThat(((Number) row.get("correct_count")).intValue()).isEqualTo(correct);
    }

    /** 옛 코드처럼 점수 내림차순으로 1, 2, 3 ... 순위를 매겨 저장 */
    private void legacyGame(String genre, Map<Long, Integer> scores) {
        GameHistory history = GameHistory.builder().playGenre(genre).build();
        int[] rank = {1};
        scores.entrySet().stream()
                .sorted(Map.Entry.<Long, Integer>comparingByValue().reversed())
                .forEach(e -> history.getResults().add(GameHistoryResult.builder()
                        .user(em.getReference(Users.class, e.getKey()))
                        .gameHistory(history)
                        .finalScore(e.getValue())
                        .ranking(rank[0]++)
                        .build()));
        em.persist(history);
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
