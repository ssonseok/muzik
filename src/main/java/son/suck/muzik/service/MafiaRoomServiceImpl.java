package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.*;
import son.suck.muzik.repository.GameParticipantRepository;
import son.suck.muzik.repository.GameRoomRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class MafiaRoomServiceImpl implements MafiaRoomService {

    private final GameRoomRepository gameRoomRepository;
    private final GameParticipantRepository gameParticipantRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final SimpMessagingTemplate messagingTemplate;
    private final MafiaPlayService mafiaPlayService;
    private final UserActivityService userActivityService;
    private final RoomService roomService;

    @Override
    @Transactional
    public MafiaRoomResponse createRoom(MafiaCreateRoomRequestDto request, Long hostUserId) {
        GameRoom room = GameRoom.miniGameRoomBuilder()
                .roomName(request.getRoomName())
                .maxPlayers(request.getMaxPlayers())
                .password(null)
                .roomType(RoomType.mafia)
                .build();

        return new MafiaRoomResponse(roomService.create(room, hostUserId));
    }

    @Override
    public List<MafiaRoomResponse> getRoomList() {
        return roomService.findWaitingRooms(RoomType.mafia).stream()
                .map(MafiaRoomResponse::new)
                .toList();
    }

    @Override
    @Transactional
    public void joinRoom(Long roomId, Long userId) {
        if (roomService.join(roomId, userId)) {
            broadcastParticipants(roomId);
        }
    }

    /**
     * 참가자 목록 자체를 방송 (1 쿼리)
     * 기존: "UPDATE" 문자열만 보내서 방 인원 N명이 각자 GET /participants + GET /my-info 를 다시 호출
     *       -> 12명 방 기준 입장 1회에 HTTP 24건, 쿼리 198개
     * JPQL 조회 직전 자동 flush 로 방금 추가/삭제/방장 위임된 내용이 반영된 목록을 보낸다.
     */
    private void broadcastParticipants(Long roomId) {
        messagingTemplate.convertAndSend(
                "/sub/room/" + roomId + "/participants",
                getParticipants(roomId)
        );
    }

    @Override
    @Transactional
    public void leaveRoom(Long roomId, Long userId) {
        boolean roomDeleted = roomService.leave(roomId, userId);
        if (!roomDeleted) {
            broadcastParticipants(roomId);
        }
    }

    @Override
    @Transactional
    public void startGame(Long roomId, Long hostUserId) {
        GameRoom gameRoom = gameRoomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 방입니다."));

        boolean isHost = gameRoom.getParticipants().stream()
                .anyMatch(p -> p.getUser().getId().equals(hostUserId) && p.isHost());

        if (!isHost) {
            throw new IllegalStateException("방장만 게임을 시작할 수 있습니다.");
        }

        if (gameRoom.getRoomStatus() != RoomStatus.WAITING) {
            throw new IllegalStateException("이미 게임이 시작되었거나 대기 중이 아닌 방입니다.");
        }

        int totalPlayers = gameRoom.getParticipants().size();
        gameRoom.getRoomType().validateStartPlayers(totalPlayers);

        gameRoom.updateStatus(RoomStatus.PLAYING);

        assignRolesToParticipants(
                gameRoom.getParticipants(),
                totalPlayers
        );

        userActivityService.startPlaying(
                gameRoom.getParticipants().stream()
                        .map(p -> p.getUser().getId())
                        .toList()
        );

        eventPublisher.publishEvent(
                new MafiaStartEventDto(roomId, totalPlayers)
        );
    }

    //역할 배분 헬퍼 메서드
    private void assignRolesToParticipants(List<GameParticipant> participants, int totalPlayers) {
        List<Mafia_Role> roles = new ArrayList<>();

        //마피아 수 산정 (4~6명: 1명 / 7~10명: 2명 / 11~12명: 3명)
        int mafiaCount = 1;
        if (totalPlayers >= 7 && totalPlayers <= 10) {
            mafiaCount = 2;
        } else if (totalPlayers >= 11) {
            mafiaCount = 3;
        }

        for (int i = 0; i < mafiaCount; i++) {
            roles.add(Mafia_Role.MAFIA);
        }

        roles.add(Mafia_Role.POLICE);

        if (totalPlayers >= 5) {
            roles.add(Mafia_Role.DOCTOR);
        }

        if (totalPlayers >= 6) {
            roles.add(Mafia_Role.SOLDIER);
        }

        while (roles.size() < totalPlayers) {
            roles.add(Mafia_Role.CITIZEN);
        }

        Collections.shuffle(roles);

        for (int i = 0; i < totalPlayers; i++) {
            participants.get(i).assignRole(roles.get(i));
        }
    }

    @Override
    @Transactional
    public void updateRoomPhase(Long roomId, GamePhase phase) {
        GameRoom gameRoom = gameRoomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 방입니다."));
        gameRoom.updatePhase(phase);
    }

    @Override
    public MafiaMyInfoResponse getMyInfo(Long roomId, Long userId) {
        GameParticipant participant = gameParticipantRepository.findByGameRoomIdAndUserIdWithUserAndRoom(roomId, userId)
                .orElseThrow(() -> new IllegalArgumentException("참여 정보를 찾을 수 없습니다. roomId: " + roomId + ", userId: " + userId));

        return new MafiaMyInfoResponse(
                participant.getId(),
                participant.getUser().getNickname(),
                participant.getMafiaRole(),
                participant.isAlive(),
                participant.isHost(),
                participant.getGameRoom().getGamePhase()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<MafiaParticipantResponse> getParticipants(Long roomId) {

        // 유저 fetch join (기존 findByGameRoomId 는 참가자마다 유저를 따로 조회하는 N+1)
        List<GameParticipant> participants =
                gameParticipantRepository.findByGameRoomIdWithUser(roomId);

        return participants.stream()
                .map(participant -> new MafiaParticipantResponse(
                        participant.getId(),
                        participant.getUser().getNickname(),
                        participant.isAlive(),
                        participant.isHost()
                ))
                .toList();
    }

    @Override
    @Transactional
    public void restartGame(Long roomId, Long hostUserId) {

        GameRoom gameRoom = gameRoomRepository.findById(roomId)
                .orElseThrow(() ->
                        new IllegalArgumentException("존재하지 않는 방입니다.")
                );

        boolean isHost = gameRoom.getParticipants().stream()
                .anyMatch(p ->
                        p.getUser().getId().equals(hostUserId)
                                && p.isHost()
                );

        if (!isHost) {
            throw new IllegalStateException(
                    "방장만 게임을 다시 시작할 수 있습니다."
            );
        }

        if (gameRoom.getRoomStatus() != RoomStatus.END) {
            throw new IllegalStateException(
                    "종료된 게임만 다시 시작할 수 있습니다."
            );
        }

        gameRoom.getRoomType().validateStartPlayers(gameRoom.getParticipants().size());

        gameRoom.updateStatus(RoomStatus.WAITING);
        gameRoom.updatePhase(GamePhase.WAITING);

        for (GameParticipant participant : gameRoom.getParticipants()) {
            participant.resetGameState();
        }
        mafiaPlayService.resetGameData(roomId);
        gameRoomRepository.save(gameRoom);
    }
}
