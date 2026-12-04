package son.suck.muzik.dto;

import lombok.Getter;
import son.suck.muzik.domain.GameRoom;
import son.suck.muzik.domain.LiarMode;
import son.suck.muzik.domain.RoomStatus;

@Getter
public class LiarRoomResponse {

    private final Long roomId;
    private final String roomName;
    private final int currentPlayers;
    private final int maxPlayers;
    private final RoomStatus roomStatus;
    private final LiarMode mode;
    private final String modeName;
    private final int minPlayers;

    public LiarRoomResponse(GameRoom room, LiarMode mode) {
        this.roomId = room.getId();
        this.roomName = room.getRoomName();
        this.currentPlayers = room.getParticipants().size();
        this.maxPlayers = room.getMaxPlayers();
        this.roomStatus = room.getRoomStatus();
        this.mode = mode;
        this.modeName = mode.getDisplayName();
        this.minPlayers = mode.getMinPlayers();
    }
}
