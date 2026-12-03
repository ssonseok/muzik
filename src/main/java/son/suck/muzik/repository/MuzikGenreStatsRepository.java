package son.suck.muzik.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import son.suck.muzik.domain.MuzikGenreStats;

import java.util.List;

public interface MuzikGenreStatsRepository extends JpaRepository<MuzikGenreStats, Long> {

    List<MuzikGenreStats> findByUserId(Long userId);

    /** 장르별 한 판 결과 반영 (원자적 upsert) */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO muzik_genre_stats (user_id, genre, plays, correct_count, music_count)
            VALUES (:userId, :genre, 1, :correct, :musicCount)
            ON DUPLICATE KEY UPDATE plays = plays + 1,
                                    correct_count = correct_count + :correct,
                                    music_count = music_count + :musicCount
            """, nativeQuery = true)
    void increment(@Param("userId") Long userId, @Param("genre") String genre,
                   @Param("correct") int correct, @Param("musicCount") int musicCount);
}
