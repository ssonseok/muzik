package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.GameRoom;
import son.suck.muzik.domain.RoomType;
import son.suck.muzik.dto.CreateRoomRequest;
import son.suck.muzik.dto.GameRoomDetailResponse;
import son.suck.muzik.dto.GameRoomResponse;
import son.suck.muzik.repository.GameRoomRepository;

import java.util.List;

/**
 * 노래퀴즈 방. 방 입·퇴장 규칙은 공통 RoomService 에 위임하고, 곡 조건 설정과 응답 변환만 담당한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GameRoomServiceImpl implements GameRoomService {

    private final GameRoomRepository gameRoomRepository;
    private final RoomService roomService;

    @Override
    @Transactional
    public GameRoomResponse createRoom(CreateRoomRequest request, Long hostUserId) {
        GameRoom room = GameRoom.builder()
                .roomName(request.getRoomName())
                .maxPlayers(request.getMaxPlayers())
                .password(request.getPassword())
                .genre(request.getGenre())
                .startYear(request.getStartYear())
                .endYear(request.getEndYear())
                .musicCount(request.getMusicCount())
                .build();

        return new GameRoomResponse(roomService.create(room, hostUserId));
    }

    @Override
    public List<GameRoomResponse> getWaitingRooms() {
        return roomService.findWaitingRooms(RoomType.muzik).stream()
                .map(GameRoomResponse::new)
                .toList();
    }

    @Override
    @Transactional
    public void enterRoom(Long roomId, Long userId) {
        roomService.join(roomId, userId);
    }

    @Override
    public GameRoomDetailResponse getRoomDetail(Long roomId) {
        GameRoom gameRoom = gameRoomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 방입니다. ID: " + roomId));

        return new GameRoomDetailResponse(gameRoom);
    }

    @Override
    @Transactional
    public void leaveRoom(Long roomId, Long userId) {
        roomService.leave(roomId, userId);
    }
}
