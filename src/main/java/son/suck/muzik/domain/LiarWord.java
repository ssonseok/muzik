package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 라이어 게임 제시어. 바보 모드는 같은 카테고리에서 두 단어를 뽑으므로 카테고리마다 단어가 2개 이상 있어야 한다.
 * 기본 단어는 서버 시작 시 테이블이 비어 있으면 resources/liar/words.csv 에서 채운다 (LiarWordSeeder).
 */
@Entity
@Table(name = "liar_word",
        uniqueConstraints = @UniqueConstraint(name = "uk_liar_word", columnNames = {"category", "word"}),
        indexes = @Index(name = "idx_liar_word_category", columnList = "category"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LiarWord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "word_id")
    private Long id;

    @Column(nullable = false, length = 30)
    private String category;

    @Column(nullable = false, length = 50)
    private String word;

    public LiarWord(String category, String word) {
        this.category = category;
        this.word = word;
    }
}
