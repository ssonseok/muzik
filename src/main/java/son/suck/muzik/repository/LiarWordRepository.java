package son.suck.muzik.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import son.suck.muzik.domain.LiarWord;

import java.util.List;

public interface LiarWordRepository extends JpaRepository<LiarWord, Long> {

    @Query("select distinct w.category from LiarWord w order by w.category")
    List<String> findCategories();

    List<LiarWord> findByCategory(String category);
}
