package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.*;
import son.suck.muzik.repository.GameParticipantRepository;
import son.suck.muzik.repository.GameRoomRepository;
import son.suck.muzik.repository.UsersRepository;
import son.suck.muzik.service.RoomChangedEvent.Change;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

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
    private final ApplicationEventPublisher eventPublisher;

    /** 방 저장 + 방장 입장 (방 설정은 게임별 서비스가 만들어서 넘김) */
    @Transactional
    public GameRoom create(GameRoom room, Long hostUserId) {
        Users host = findUser(hostUserId);

        GameRoom saved = gameRoomRepository.save(room);
        GameParticipant hostParticipant = gameParticipantRepository.save(GameParticipant.builder()
                .user(host)
                .gameRoom(saved)
                .isHost(true)
                .build());
        // 같은 트랜잭션에서 방송하는 로비 목록이 이 방의 인원을 1명으로 보도록 컬렉션에도 반영
        saved.getParticipants().add(hostParticipant);
        userActivityService.enterRoom(hostUserId, saved.getId());

        publish(saved, Change.CREATED, false);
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

        publish(room, Change.JOINED, false);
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
                .filter(p -> !p.isLeftGame())
                .filter(p -> p.getUser().getId().equals(userId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("해당 방의 참여자가 아닙니다. User ID: " + userId));

        String nickname = target.getUser().getNickname();

        if (room.getRoomType().keepsSeatWhilePlaying() && room.getRoomStatus() == RoomStatus.PLAYING) {
            return leaveDuringGame(room, target, userId, nickname);
        }

        room.getParticipants().remove(target);
        gameParticipantRepository.delete(target);
        userActivityService.leaveRoom(userId);

        if (room.getParticipants().isEmpty()) {
            gameRoomRepository.delete(room);
            publishLeft(room, true, userId, nickname, false);
            return true;
        }

        if (target.isHost()) {
            room.getParticipants().get(0).updateHost(true);
        }
        publishLeft(room, false, userId, nickname, false);
        return false;
    }

    /**
     * 진행 중인 게임(자리 유지 게임, 마피아)에서 나감 = 탈주.
     *
     * [기존 문제] 참가자 행을 즉시 삭제해서, 그 사람을 지목한 밤 행동·투표를 정산할 때 조회 실패 예외가 나고
     *             단계 타이머가 다음 단계를 예약하지 못해 게임이 멈췄다.
     * [변경] 행은 남기고 탈주(=사망) 표시만 한다. 게임 쪽 리스너가 즉시 승패를 판정하고,
     *        게임이 끝나면 탈주자 행을 정리한다. 남은 사람이 없으면 방을 삭제한다.
     */
    private boolean leaveDuringGame(GameRoom room, GameParticipant target, Long userId, String nickname) {
        boolean wasHost = target.isHost();
        target.leaveDuringGame();
        userActivityService.leaveRoom(userId);

        List<GameParticipant> remaining = activeParticipants(room);
        if (remaining.isEmpty()) {
            gameRoomRepository.delete(room);
            publishLeft(room, true, userId, nickname, true);
            return true;
        }

        if (wasHost) {
            remaining.get(0).updateHost(true);
        }
        publishLeft(room, false, userId, nickname, true);
        return false;
    }

    private static List<GameParticipant> activeParticipants(GameRoom room) {
        return room.getParticipants().stream()
                .filter(p -> !p.isLeftGame())
                .toList();
    }

    /** 자동 퇴장 판단용: 방 종류·상태와 현재 참가자 (방이 없으면 empty) */
    @Transactional(readOnly = true)
    public Optional<RoomSnapshot> snapshot(Long roomId) {
        return gameRoomRepository.findById(roomId)
                .map(room -> new RoomSnapshot(
                        room.getRoomType(),
                        room.getRoomStatus(),
                        // 탈주한 사람은 이미 방을 떠난 것이므로 제외 (자동 퇴장 판단은 남아 있는 사람 기준)
                        activeParticipants(room).stream()
                                .map(p -> p.getUser().getId())
                                .collect(Collectors.toUnmodifiableSet())));
    }

    public record RoomSnapshot(RoomType roomType, RoomStatus status, Set<Long> participantIds) {
    }

    /**
     * 같은 트랜잭션 안에서 리스너가 실행된다 (리스너의 조회는 자동 flush 로 방금 바뀐 내용을 본다).
     * 커밋 후 방송(@TransactionalEventListener)은 롤백되는 테스트 트랜잭션에서 실행되지 않아
     * 방송 내용·쿼리 수를 검증할 수 없으므로 기존 마피아 방송과 같은 방식을 유지했다.
     */
    private void publish(GameRoom room, Change change, boolean roomDeleted) {
        eventPublisher.publishEvent(new RoomChangedEvent(room.getId(), room.getRoomType(), change, roomDeleted));
    }

    private void publishLeft(GameRoom room, boolean roomDeleted, Long userId, String nickname, boolean duringGame) {
        eventPublisher.publishEvent(new RoomChangedEvent(
                room.getId(), room.getRoomType(), Change.LEFT, roomDeleted, userId, nickname, duringGame));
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
