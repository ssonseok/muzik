package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 노래 퀴즈 한 판의 상세 (game_record 와 1:1, 같은 PK).
 * musicCount 는 방 설정값이 아니라 실제로 출제된 곡 수 (조건에 맞는 곡이 부족하면 설정보다 적다) — 정답률의 분모.
 */
@Entity
@Table(name = "muzik_record_detail")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MuzikRecordDetail {

    @Id
    @Column(name = "record_id")
    private Long id;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_id")
    private GameRecord record;

    @Column(nullable = false, length = 30)
    private String genre;

    /** 출제된 곡 수 */
    @Column(nullable = false)
    private int musicCount;

    private Integer startYear;

    private Integer endYear;

    @Builder
    public MuzikRecordDetail(GameRecord record, String genre, int musicCount, Integer startYear, Integer endYear) {
        this.record = record;
        this.genre = genre;
        this.musicCount = musicCount;
        this.startYear = startYear;
        this.endYear = endYear;
    }
}
