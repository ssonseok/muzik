package son.suck.muzik.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import son.suck.muzik.domain.MafiaRoleStats;

import java.util.List;

public interface MafiaRoleStatsRepository extends JpaRepository<MafiaRoleStats, Long> {

    List<MafiaRoleStats> findByUserId(Long userId);

    /** 직업별 한 판 결과 반영 (원자적 upsert) */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO mafia_role_stats (user_id, role, plays, wins, survived)
            VALUES (:userId, :role, 1, :win, :survived)
            ON DUPLICATE KEY UPDATE plays = plays + 1, wins = wins + :win, survived = survived + :survived
            """, nativeQuery = true)
    void increment(@Param("userId") Long userId, @Param("role") String role,
                   @Param("win") int win, @Param("survived") int survived);
}
