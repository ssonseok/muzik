package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.*;
import son.suck.muzik.repository.GameParticipantRepository;
import son.suck.muzik.repository.GameRoomRepository;
import son.suck.muzik.repository.UsersRepository;

import java.util.List;

/**
 * 모든 게임이 공통으로 쓰는 방 관리 (생성 / 입장 / 퇴장 / 대기 목록).
 *
 * 기존에는 노래퀴즈(GameRoomServiceImpl)와 마피아(MafiaRoomServiceImpl)에 같은 로직이 각각 구현되어 있었다.
 * 게임별 서비스는 방 설정(곡 조건 등)과 게임 진행만 담당하고, 방 입·퇴장 규칙은 여기 한 곳에서 관리한다.
 * 새 게임은 RoomType 상수를 추가하고 이 서비스를 그대로 사용한다.
 */
@Service
@RequiredArgsConstructor
public class RoomService {

    private final GameRoomRepository gameRoomRepository;
    private final GameParticipantRepository gameParticipantRepository;
    private final UsersRepository usersRepository;
    private final UserActivityService userActivityService;

    /** 방 저장 + 방장 입장 (방 설정은 게임별 서비스가 만들어서 넘김) */
    @Transactional
    public GameRoom create(GameRoom room, Long hostUserId) {
        Users host = findUser(hostUserId);

        GameRoom saved = gameRoomRepository.save(room);
        gameParticipantRepository.save(GameParticipant.builder()
                .user(host)
                .gameRoom(saved)
                .isHost(true)
                .build());
        userActivityService.enterRoom(hostUserId, saved.getId());

        return saved;
    }

    /** 입장 가능한(대기 중) 방 목록 - 참가자까지 한 번에 조회 */
    @Transactional(readOnly = true)
    public List<GameRoom> findWaitingRooms(RoomType roomType) {
        return gameRoomRepository.findByRoomTypeAndRoomStatusOrderByIdDesc(roomType, RoomStatus.WAITING);
    }

    /**
     * 입장. 이미 참가 중이면 아무것도 하지 않는다 (새로고침·중복 클릭에도 안전).
     *
     * @return 새로 입장했으면 true, 이미 참가 중이었으면 false
     */
    @Transactional
    public boolean join(Long roomId, Long userId) {
        GameRoom room = findRoom(roomId);
        Users user = findUser(userId);

        if (room.getRoomStatus() != RoomStatus.WAITING) {
            throw new IllegalStateException("이미 게임이 시작되었거나 입장할 수 없는 방입니다.");
        }
        if (isParticipant(room, userId)) {
            return false;
        }
        if (room.getParticipants().size() >= room.getMaxPlayers()) {
            throw new IllegalStateException("방이 가득 찼습니다.");
        }

        GameParticipant participant = GameParticipant.builder()
                .user(user)
                .gameRoom(room)
                .isHost(false)
                .build();
        gameParticipantRepository.save(participant);
        room.getParticipants().add(participant);
        userActivityService.enterRoom(userId, roomId);

        return true;
    }

    /**
     * 퇴장. 마지막 사람이면 방 삭제, 방장이면 가장 먼저 들어온 사람에게 위임.
     *
     * @return 방이 삭제되었으면 true
     * @throws IllegalArgumentException 방이 없거나 참가자가 아님 (자동 퇴장 스케줄러는 "이미 나감"으로 처리)
     */
    @Transactional
    public boolean leave(Long roomId, Long userId) {
        GameRoom room = findRoom(roomId);

        GameParticipant target = room.getParticipants().stream()
                .filter(p -> p.getUser().getId().equals(userId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("해당 방의 참여자가 아닙니다. User ID: " + userId));

        room.getParticipants().remove(target);
        gameParticipantRepository.delete(target);
        userActivityService.leaveRoom(userId);

        if (room.getParticipants().isEmpty()) {
            gameRoomRepository.delete(room);
            return true;
        }

        if (target.isHost()) {
            room.getParticipants().get(0).updateHost(true);
        }
        return false;
    }

    private boolean isParticipant(GameRoom room, Long userId) {
        return room.getParticipants().stream()
                .anyMatch(p -> p.getUser().getId().equals(userId));
    }

    private GameRoom findRoom(Long roomId) {
        return gameRoomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 방입니다. ID: " + roomId));
    }

    private Users findUser(Long userId) {
        return usersRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 유저입니다. ID: " + userId));
    }
}
