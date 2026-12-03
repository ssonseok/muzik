package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 한 판에서 참가자 한 명의 결과 (모든 게임 공통: 승패).
 * - (record, user) 유니크: 같은 판에 같은 사람이 두 번 기록되지 않음
 * - (user, record) 인덱스: "내 전적" 을 최신순으로 페이징 조회
 */
@Entity
@Table(name = "game_record_player",
        uniqueConstraints = @UniqueConstraint(name = "uk_record_player", columnNames = {"record_id", "user_id"}),
        indexes = @Index(name = "idx_record_player_user", columnList = "user_id, record_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GameRecordPlayer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "record_player_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_id", nullable = false)
    private GameRecord record;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private GameResult result;

    GameRecordPlayer(GameRecord record, Users user, GameResult result) {
        this.record = record;
        this.user = user;
        this.result = result;
    }
}
