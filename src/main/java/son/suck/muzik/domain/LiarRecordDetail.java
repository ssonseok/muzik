package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 라이어 한 판의 상세 (game_record 와 1:1, 같은 PK) */
@Entity
@Table(name = "liar_record_detail")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LiarRecordDetail {

    @Id
    @Column(name = "record_id")
    private Long id;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_id")
    private GameRecord record;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LiarMode mode;

    @Column(nullable = false, length = 30)
    private String category;

    @Column(nullable = false, length = 50)
    private String word;

    /** 바보 모드에서 바보가 받은 단어 */
    @Column(length = 50)
    private String foolWord;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private LiarTeam winnerTeam;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private LiarEndReason endReason;

    /** 진행된 설명 라운드 수 (스파이가 제거되면 2) */
    @Column(nullable = false)
    private int rounds;

    @Builder
    public LiarRecordDetail(GameRecord record, LiarMode mode, String category, String word, String foolWord,
                            LiarEndReason endReason, int rounds) {
        this.record = record;
        this.mode = mode;
        this.category = category;
        this.word = word;
        this.foolWord = foolWord;
        this.winnerTeam = endReason.winner();
        this.endReason = endReason;
        this.rounds = rounds;
    }
}
