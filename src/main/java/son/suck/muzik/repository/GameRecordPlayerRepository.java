package son.suck.muzik.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import son.suck.muzik.domain.GameRecordPlayer;

import java.util.List;

public interface GameRecordPlayerRepository extends JpaRepository<GameRecordPlayer, Long> {

    List<GameRecordPlayer> findByRecordId(Long recordId);
}
