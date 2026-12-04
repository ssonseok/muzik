package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 라이어 한 판에서 참가자 한 명의 상세 결과 (game_record_player 와 1:1, 같은 PK) */
@Entity
@Table(name = "liar_player_result")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LiarPlayerResult {

    @Id
    @Column(name = "record_player_id")
    private Long id;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_player_id")
    private GameRecordPlayer recordPlayer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private LiarRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private LiarTeam team;

    /** 투표로 제거됨 (스파이) */
    @Column(nullable = false)
    private boolean eliminated;

    /** 게임 도중 나감 - 팀이 이겨도 결과는 패배 */
    @Column(nullable = false)
    private boolean leftGame;

    @Builder
    public LiarPlayerResult(GameRecordPlayer recordPlayer, LiarRole role, boolean eliminated, boolean leftGame) {
        this.recordPlayer = recordPlayer;
        this.role = role;
        this.team = LiarTeam.of(role);
        this.eliminated = eliminated;
        this.leftGame = leftGame;
    }
}
