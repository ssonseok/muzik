package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 유저별 노래 퀴즈 누적 통계 (내 정보의 정답률·최고점).
 * 판수·승수(1위 횟수)는 공통 user_game_stats 에 있고, 여기에는 노래 퀴즈 전용 숫자만 둔다.
 * 원본은 muzik_player_result + muzik_record_detail, 갱신은 MuzikUserStatsRepository.increment 로 원자적 증가.
 * 정답률 = correctCount / musicCount (내가 참가한 판에서 출제된 곡 기준)
 */
@Entity
@Table(name = "muzik_user_stats",
        uniqueConstraints = @UniqueConstraint(name = "uk_muzik_user_stats", columnNames = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MuzikUserStats {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "muzik_stats_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @Column(nullable = false)
    private long totalScore;

    @Column(nullable = false)
    private int bestScore;

    /** 맞힌 곡 수 합계 */
    @Column(nullable = false)
    private int correctCount;

    /** 참가한 판에서 출제된 곡 수 합계 (정답률의 분모) */
    @Column(nullable = false)
    private int musicCount;
}
