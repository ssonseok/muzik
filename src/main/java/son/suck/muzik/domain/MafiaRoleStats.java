package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 유저 × 마피아 직업 누적 통계 (내 정보의 "직업별 승률").
 * 원본은 mafia_player_result, 갱신은 MafiaRoleStatsRepository.increment 로 원자적 증가.
 */
@Entity
@Table(name = "mafia_role_stats",
        uniqueConstraints = @UniqueConstraint(name = "uk_mafia_role_stats", columnNames = {"user_id", "role"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MafiaRoleStats {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "role_stats_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Mafia_Role role;

    @Column(nullable = false)
    private int plays;

    @Column(nullable = false)
    private int wins;

    @Column(nullable = false)
    private int survived;
}
