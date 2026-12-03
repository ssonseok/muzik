package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 마피아 한 판의 상세 (game_record 와 1:1, 같은 PK) */
@Entity
@Table(name = "mafia_record_detail")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MafiaRecordDetail {

    @Id
    @Column(name = "record_id")
    private Long id;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_id")
    private GameRecord record;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MafiaTeam winnerTeam;

    /** 정산된 밤의 수 (= 진행된 일수) */
    @Column(nullable = false)
    private int nightsPlayed;

    @Column(nullable = false)
    private int mafiaCount;

    @Builder
    public MafiaRecordDetail(GameRecord record, MafiaTeam winnerTeam, int nightsPlayed, int mafiaCount) {
        this.record = record;
        this.winnerTeam = winnerTeam;
        this.nightsPlayed = nightsPlayed;
        this.mafiaCount = mafiaCount;
    }
}
