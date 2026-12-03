package son.suck.muzik.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import son.suck.muzik.domain.GameRecord;

public interface GameRecordRepository extends JpaRepository<GameRecord, Long> {
}
