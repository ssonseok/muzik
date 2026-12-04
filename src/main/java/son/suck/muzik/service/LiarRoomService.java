package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.LiarCreateRoomRequest;
import son.suck.muzik.dto.LiarParticipantResponse;
import son.suck.muzik.dto.LiarRoomResponse;
import son.suck.muzik.repository.GameParticipantRepository;
import son.suck.muzik.repository.GameRoomRepository;
import son.suck.muzik.repository.LiarRoomConfigRepository;
import son.suck.muzik.repository.LiarWordRepository;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 라이어 방 (생성·목록·입장·퇴장). 방 입·퇴장 규칙은 공통 RoomService 에 위임하고,
 * 여기서는 라이어 전용 설정(모드)만 다룬다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LiarRoomService {

    private final RoomService roomService;
    private final LiarRoomConfigRepository configRepository;
    private final GameParticipantRepository participantRepository;
    private final LiarWordRepository wordRepository;
    private final GameRoomRepository roomRepository;

    @Transactional
    public LiarRoomResponse createRoom(LiarCreateRoomRequest request, Long hostUserId) {
        LiarMode mode = request.getMode();
        if (request.getMaxPlayers() < mode.getMinPlayers()) {
            throw new IllegalArgumentException(
                    mode.getDisplayName() + " 모드는 최소 " + mode.getMinPlayers() + "명이 필요해서 정원을 그보다 적게 정할 수 없습니다.");
        }
        String category = resolveCategory(request.getCategory(), mode);

        GameRoom room = GameRoom.miniGameRoomBuilder()
                .roomName(request.getRoomName())
                .maxPlayers(request.getMaxPlayers())
                .password(null)
                .roomType(RoomType.liar)
                .build();
        GameRoom saved = roomService.create(room, hostUserId);
        LiarRoomConfig config = configRepository.save(new LiarRoomConfig(saved.getId(), mode, category));
        return new LiarRoomResponse(saved, config);
    }

    /** 대기 중인 방 + 모드 (방 목록 1 쿼리 + 설정 1 쿼리) */
    public List<LiarRoomResponse> getRoomList() {
        List<GameRoom> rooms = roomService.findWaitingRooms(RoomType.liar);
        Map<Long, LiarRoomConfig> configs = configRepository.findAllById(rooms.stream().map(GameRoom::getId).toList())
                .stream()
                .collect(Collectors.toMap(LiarRoomConfig::getRoomId, Function.identity()));
        return rooms.stream()
                .filter(room -> configs.containsKey(room.getId()))
                .map(room -> new LiarRoomResponse(room, configs.get(room.getId())))
                .toList();
    }

    @Transactional
    public void joinRoom(Long roomId, Long userId) {
        roomService.join(roomId, userId);
    }

    @Transactional
    public void leaveRoom(Long roomId, Long userId) {
        roomService.leave(roomId, userId);
    }

    /** 방 만들기 화면의 카테고리 선택지 */
    public List<String> getCategories() {
        return wordRepository.findCategories();
    }

    /**
     * 방장이 고른 카테고리 확인. 비어 있으면 null(매 판 무작위).
     * 고른 카테고리에는 이 모드가 쓸 단어(바보 모드는 2개)가 있어야 한다.
     */
    private String resolveCategory(String requested, LiarMode mode) {
        if (requested == null || requested.isBlank()) {
            return null;
        }
        String category = requested.strip();
        int needed = mode.needsFoolWord() ? 2 : 1;
        if (wordRepository.findByCategory(category).size() < needed) {
            throw new IllegalArgumentException("선택할 수 없는 카테고리입니다: " + category);
        }
        return category;
    }

    /** 방 화면용: 방 이름·모드·현재 인원 */
    public LiarRoomResponse getRoom(Long roomId) {
        GameRoom room = roomRepository.findById(roomId)
                .filter(r -> r.getRoomType() == RoomType.liar)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 라이어 방입니다. ID: " + roomId));
        return new LiarRoomResponse(room, configRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 라이어 방입니다. ID: " + roomId)));
    }

    public LiarMode getMode(Long roomId) {
        return configRepository.findById(roomId)
                .map(LiarRoomConfig::getMode)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 라이어 방입니다. ID: " + roomId));
    }

    public List<LiarParticipantResponse> getParticipants(Long roomId) {
        return participantRepository.findByGameRoomIdWithUser(roomId).stream()
                .map(p -> new LiarParticipantResponse(
                        p.getId(), p.getUser().getId(), p.getUser().getNickname(), p.isHost(), p.isLeftGame()))
                .toList();
    }
}
