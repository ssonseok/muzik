package son.suck.muzik.dto;

import lombok.Getter;
import son.suck.muzik.domain.GameRoom;
import son.suck.muzik.domain.LiarMode;
import son.suck.muzik.domain.LiarRoomConfig;
import son.suck.muzik.domain.RoomStatus;

@Getter
public class LiarRoomResponse {

    /** 방장이 카테고리를 정하지 않았을 때 화면에 보여 줄 이름 */
    public static final String RANDOM_CATEGORY_NAME = "랜덤";

    private final Long roomId;
    private final String roomName;
    private final int currentPlayers;
    private final int maxPlayers;
    private final RoomStatus roomStatus;
    private final LiarMode mode;
    private final String modeName;
    private final int minPlayers;
    /** 고정된 제시어 카테고리 (null = 매 판 무작위) */
    private final String category;
    private final String categoryName;

    public LiarRoomResponse(GameRoom room, LiarRoomConfig config) {
        this.roomId = room.getId();
        this.roomName = room.getRoomName();
        this.currentPlayers = room.getParticipants().size();
        this.maxPlayers = room.getMaxPlayers();
        this.roomStatus = room.getRoomStatus();
        this.mode = config.getMode();
        this.modeName = config.getMode().getDisplayName();
        this.minPlayers = config.getMode().getMinPlayers();
        this.category = config.getCategory();
        this.categoryName = config.getCategory() == null ? RANDOM_CATEGORY_NAME : config.getCategory();
    }
}
