package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 노래 퀴즈 한 판에서 참가자 한 명의 상세 결과 (game_record_player 와 1:1, 같은 PK).
 * 정답률·장르별 정답률·최고점 통계의 원본 데이터.
 */
@Entity
@Table(name = "muzik_player_result")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MuzikPlayerResult {

    @Id
    @Column(name = "record_player_id")
    private Long id;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_player_id")
    private GameRecordPlayer recordPlayer;

    @Column(nullable = false)
    private int score;

    /** 맞힌 곡 수 */
    @Column(nullable = false)
    private int correctCount;

    /** 순위 (동점은 같은 순위: 1, 1, 3) */
    @Column(nullable = false)
    private int ranking;

    @Builder
    public MuzikPlayerResult(GameRecordPlayer recordPlayer, int score, int correctCount, int ranking) {
        this.recordPlayer = recordPlayer;
        this.score = score;
        this.correctCount = correctCount;
        this.ranking = ranking;
    }
}
