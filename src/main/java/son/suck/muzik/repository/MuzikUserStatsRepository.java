package son.suck.muzik.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import son.suck.muzik.domain.MuzikUserStats;

import java.util.Optional;

public interface MuzikUserStatsRepository extends JpaRepository<MuzikUserStats, Long> {

    Optional<MuzikUserStats> findByUserId(Long userId);

    /** 한 판 결과 반영 (원자적 upsert). 최고점은 DB 에서 GREATEST 로 비교해 동시 갱신에도 큰 값이 남는다 */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO muzik_user_stats (user_id, total_score, best_score, correct_count, music_count)
            VALUES (:userId, :score, :score, :correct, :musicCount)
            ON DUPLICATE KEY UPDATE total_score = total_score + :score,
                                    best_score = GREATEST(best_score, :score),
                                    correct_count = correct_count + :correct,
                                    music_count = music_count + :musicCount
            """, nativeQuery = true)
    void increment(@Param("userId") Long userId, @Param("score") int score,
                   @Param("correct") int correct, @Param("musicCount") int musicCount);
}
