package son.suck.muzik.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import son.suck.muzik.domain.RoomType;
import son.suck.muzik.domain.UserGameStats;

import java.util.Optional;

public interface UserGameStatsRepository extends JpaRepository<UserGameStats, Long> {

    Optional<UserGameStats> findByUserIdAndGameType(Long userId, RoomType gameType);

    /**
     * 한 판 결과 반영: 행이 없으면 만들고, 있으면 DB 에서 직접 더한다 (원자적 upsert).
     * 읽고-더하고-쓰는 방식은 같은 유저의 판이 동시에 끝나면 한쪽 증가가 사라질 수 있어 쓰지 않는다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO user_game_stats (user_id, game_type, plays, wins, leaves)
            VALUES (:userId, :gameType, 1, :win, :left)
            ON DUPLICATE KEY UPDATE plays = plays + 1, wins = wins + :win, leaves = leaves + :left
            """, nativeQuery = true)
    void increment(@Param("userId") Long userId, @Param("gameType") String gameType,
                   @Param("win") int win, @Param("left") int left);
}
