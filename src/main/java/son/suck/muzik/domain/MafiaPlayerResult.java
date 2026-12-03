package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 마피아 한 판에서 참가자 한 명의 상세 결과 (game_record_player 와 1:1, 같은 PK).
 * 직업별 승률, 생존율, 사망 원인 통계의 원본 데이터.
 */
@Entity
@Table(name = "mafia_player_result")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MafiaPlayerResult {

    @Id
    @Column(name = "record_player_id")
    private Long id;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_player_id")
    private GameRecordPlayer recordPlayer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Mafia_Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MafiaTeam team;

    @Column(nullable = false)
    private boolean survived;

    /** 게임 도중 나감(탈주) - 팀이 이겨도 결과는 패배 */
    @Column(nullable = false)
    private boolean leftGame;

    /** 사망 원인 (생존자는 null) */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private MafiaDeathCause deathCause;

    @Builder
    public MafiaPlayerResult(GameRecordPlayer recordPlayer, Mafia_Role role, boolean survived,
                             boolean leftGame, MafiaDeathCause deathCause) {
        this.recordPlayer = recordPlayer;
        this.role = role;
        this.team = MafiaTeam.of(role);
        this.survived = survived;
        this.leftGame = leftGame;
        this.deathCause = deathCause;
    }
}
