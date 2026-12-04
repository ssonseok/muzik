package son.suck.muzik.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import son.suck.muzik.domain.LiarWord;
import son.suck.muzik.repository.LiarWordRepository;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** 라이어 제시어 기본 데이터 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:liarword;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(LiarWordSeeder.class)
class LiarWordSeederTest {

    @Autowired
    LiarWordSeeder seeder;
    @Autowired
    LiarWordRepository repository;

    @Test
    @DisplayName("비어 있으면 파일의 단어를 넣고, 이미 있으면 다시 넣지 않는다 (서버 재시작 시 중복 없음)")
    void seedsOnlyOnce() {
        seeder.run(null);
        long first = repository.count();
        seeder.run(null);

        assertThat(first).isEqualTo(LiarWordSeeder.readWords().size()).isPositive();
        assertThat(repository.count()).isEqualTo(first);
    }

    @Test
    @DisplayName("바보 모드를 위해 모든 카테고리에 단어가 2개 이상, 같은 카테고리에 같은 단어 중복 없음")
    void everyCategoryHasAtLeastTwoDistinctWords() {
        List<LiarWord> words = LiarWordSeeder.readWords();
        Map<String, List<String>> byCategory = words.stream()
                .collect(Collectors.groupingBy(LiarWord::getCategory,
                        Collectors.mapping(LiarWord::getWord, Collectors.toList())));

        assertThat(byCategory).isNotEmpty();
        byCategory.forEach((category, list) -> {
            assertThat(list).as(category).hasSizeGreaterThanOrEqualTo(2);
            assertThat(list).as(category + " 중복").doesNotHaveDuplicates();
        });
    }
}
