package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 라이어 방 설정 (모드). game_room 에 게임 전용 컬럼을 추가하지 않기 위해 별도 테이블에 둔다.
 * 방 삭제는 공통 RoomService 가 하므로 FK 를 두지 않고, LiarRoomEventListener 가 방 삭제 이벤트에서 함께 지운다.
 */
@Entity
@Table(name = "liar_room_config")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LiarRoomConfig {

    @Id
    @Column(name = "room_id")
    private Long roomId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LiarMode mode;

    /** 방장이 정한 제시어 카테고리. null 이면 매 판 무작위 */
    @Column(length = 30)
    private String category;

    public LiarRoomConfig(Long roomId, LiarMode mode, String category) {
        this.roomId = roomId;
        this.mode = mode;
        this.category = category;
    }
}
