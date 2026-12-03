package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 끝난 게임 한 판의 기록 (모든 게임 공통 헤더).
 *
 * 공통 + 게임별 상세 구조:
 *   game_record (판)  1 : N  game_record_player (참가자별 승패)
 *   게임마다 다른 내용은 상세 테이블에 1:1 로 붙인다 (예: mafia_record_detail, mafia_player_result).
 * 새 게임은 상세 테이블만 추가하면 되고, "전체 전적·전체 승률" 같은 공통 조회는 이 두 테이블로 끝난다.
 * (기존 game_history / game_history_result 는 노래퀴즈 전용 구조라 그대로 두고 이후 이관 예정)
 */
@Entity
@Table(name = "game_record")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GameRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "record_id")
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RoomType gameType;

    /** 게임이 진행된 방 (방은 나중에 삭제될 수 있어 FK 없이 값만 보관) */
    private Long roomId;

    @Column(nullable = false)
    private int playerCount;

    @Column(nullable = false)
    private LocalDateTime endedAt;

    @OneToMany(mappedBy = "record", cascade = CascadeType.ALL)
    private List<GameRecordPlayer> players = new ArrayList<>();

    @Builder
    public GameRecord(RoomType gameType, Long roomId, int playerCount, LocalDateTime endedAt) {
        this.gameType = gameType;
        this.roomId = roomId;
        this.playerCount = playerCount;
        this.endedAt = endedAt;
    }

    public GameRecordPlayer addPlayer(Users user, GameResult result) {
        GameRecordPlayer player = new GameRecordPlayer(this, user, result);
        players.add(player);
        return player;
    }
}
