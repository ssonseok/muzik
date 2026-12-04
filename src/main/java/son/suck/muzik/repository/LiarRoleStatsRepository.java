package son.suck.muzik.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import son.suck.muzik.domain.LiarRoleStats;

import java.util.List;

public interface LiarRoleStatsRepository extends JpaRepository<LiarRoleStats, Long> {

    List<LiarRoleStats> findByUserId(Long userId);

    /** 모드·역할별 한 판 결과 반영 (원자적 upsert) */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO liar_role_stats (user_id, mode, role, plays, wins)
            VALUES (:userId, :mode, :role, 1, :win)
            ON DUPLICATE KEY UPDATE plays = plays + 1, wins = wins + :win
            """, nativeQuery = true)
    void increment(@Param("userId") Long userId, @Param("mode") String mode,
                   @Param("role") String role, @Param("win") int win);
}
