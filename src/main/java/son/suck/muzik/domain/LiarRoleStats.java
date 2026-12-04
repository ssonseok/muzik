package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 유저 × 모드 × 역할 누적 통계 (내 정보의 "일반 모드 라이어 승률" 등).
 * 원본은 liar_player_result + liar_record_detail, 갱신은 LiarRoleStatsRepository.increment 로 원자적 증가.
 */
@Entity
@Table(name = "liar_role_stats",
        uniqueConstraints = @UniqueConstraint(name = "uk_liar_role_stats", columnNames = {"user_id", "mode", "role"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LiarRoleStats {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "liar_stats_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LiarMode mode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private LiarRole role;

    @Column(nullable = false)
    private int plays;

    @Column(nullable = false)
    private int wins;
}
