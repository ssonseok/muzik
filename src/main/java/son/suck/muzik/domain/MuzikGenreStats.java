package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 유저 × 장르 노래 퀴즈 누적 통계 (내 정보의 "장르별 정답률").
 * 장르는 방 단위로 하나라서 판의 장르 = 그 판 모든 곡의 장르.
 */
@Entity
@Table(name = "muzik_genre_stats",
        uniqueConstraints = @UniqueConstraint(name = "uk_muzik_genre_stats", columnNames = {"user_id", "genre"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MuzikGenreStats {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "genre_stats_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @Column(nullable = false, length = 30)
    private String genre;

    @Column(nullable = false)
    private int plays;

    @Column(nullable = false)
    private int correctCount;

    @Column(nullable = false)
    private int musicCount;
}
