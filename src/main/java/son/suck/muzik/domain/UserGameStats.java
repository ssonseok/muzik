package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 유저 × 게임 종류 누적 통계 (모든 게임 공통: 판수·승수·탈주 수).
 *
 * 원본은 game_record_player 이고 이 테이블은 조회용 집계(비정규화)다.
 * - 내 정보의 게임별 승률, 전체 랭킹을 원본 전체 GROUP BY 없이 한 행 조회로 처리
 * - 갱신은 UserGameStatsRepository.increment (INSERT ... ON DUPLICATE KEY UPDATE) 로 원자적으로 증가
 * - 원본과 값이 같은지는 정합성 테스트로 검증, 어긋나면 원본으로 다시 계산할 수 있다
 * 게임 전용 집계(노래퀴즈 총점, 마피아 직업별)는 게임별 테이블에 둔다.
 */
@Entity
@Table(name = "user_game_stats",
        uniqueConstraints = @UniqueConstraint(name = "uk_user_game_stats", columnNames = {"user_id", "game_type"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserGameStats {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "stats_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @Enumerated(EnumType.STRING)
    @Column(name = "game_type", nullable = false, length = 30)
    private RoomType gameType;

    @Column(nullable = false)
    private int plays;

    @Column(nullable = false)
    private int wins;

    /** 게임 도중 나간 횟수 (탈주는 패배로도 집계됨) */
    @Column(nullable = false)
    private int leaves;
}
