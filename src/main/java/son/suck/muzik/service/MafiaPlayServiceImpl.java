package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.GameParticipant;
import son.suck.muzik.domain.GamePhase;
import son.suck.muzik.domain.GameRoom;
import son.suck.muzik.domain.MafiaDeathCause;
import son.suck.muzik.domain.MafiaTeam;
import son.suck.muzik.domain.Mafia_Role;
import son.suck.muzik.domain.RoomStatus;
import son.suck.muzik.dto.MafiaExecutionVoteRequestDto;
import son.suck.muzik.dto.MafiaNightActionRequestDto;
import son.suck.muzik.dto.MafiaVoteRequestDto;
import son.suck.muzik.dto.PoliceInvestigationResultResponseDto;
import son.suck.muzik.repository.GameParticipantRepository;
import son.suck.muzik.repository.GameRoomRepository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MafiaPlayServiceImpl implements MafiaPlayService {

    private final GameRoomRepository gameRoomRepository;
    private final GameParticipantRepository gameParticipantRepository;

    private final ConcurrentHashMap<Long, ConcurrentHashMap<Long, MafiaNightActionRequestDto>> nightActionStore = new ConcurrentHashMap<>();

    // 1차 지목 투표: [방ID -> {투표자ID -> 지목된대상ID}]
    private final ConcurrentHashMap<Long, ConcurrentHashMap<Long, Long>> nominationVotes = new ConcurrentHashMap<>();
    // 2차 찬반 투표: [방ID -> {투표자ID -> 찬성여부(true: 사형, false: 살림)}]
    private final ConcurrentHashMap<Long, ConcurrentHashMap<Long, Boolean>> defenseVotes = new ConcurrentHashMap<>();
    // 현재 처형 후보자 저장용 (방ID -> 후보자참여자ID)
    private final ConcurrentHashMap<Long, Long> executionTargets = new ConcurrentHashMap<>();

    // 게임 기록용: [방ID -> {참가자ID -> 사망 원인}] (밤 살해, 처형. 탈주는 참가자의 leftGame 으로 판단)
    private final ConcurrentHashMap<Long, ConcurrentHashMap<Long, MafiaDeathCause>> deathCauses = new ConcurrentHashMap<>();
    // 게임 기록용: [방ID -> 정산된 밤 수]
    private final ConcurrentHashMap<Long, Integer> nightsPlayed = new ConcurrentHashMap<>();
    private final SimpMessagingTemplate messagingTemplate;
    private final UserActivityService userActivityService;
    private final MafiaRecordService mafiaRecordService;

    @Override
    public void processNightAction(Long userId, MafiaNightActionRequestDto request) {

        validateNightAction(userId, request);
        saveNightActionToStore(userId, request);
    }

    private void validateNightAction(Long userId, MafiaNightActionRequestDto request) {
        Long roomId = request.getRoomId();
        Long targetId = request.getTargetId();
        MafiaNightActionRequestDto.ActionType actionType = request.getActionType();

        GameRoom room = gameRoomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "해당 게임방을 찾을 수 없습니다. Room ID: " + roomId));

        if (room.getGamePhase() != GamePhase.NIGHT) {
            throw new IllegalStateException("현재는 밤 페이즈가 아닙니다.");
        }

        GameParticipant participant = gameParticipantRepository
                .findByGameRoomIdAndUserId(roomId, userId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "해당 방의 참여자 정보를 찾을 수 없습니다. User ID: " + userId));

        if (!participant.isAlive()) {
            throw new IllegalStateException(
                    "사망한 유저는 밤 행동을 수행할 수 없습니다.");
        }

        GameParticipant target = gameParticipantRepository.findById(targetId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "행동 대상 참가자를 찾을 수 없습니다. Target ID: " + targetId));

        if (!target.getGameRoom().getId().equals(roomId)) {
            throw new IllegalArgumentException("해당 방의 참가자가 아닙니다.");
        }

        if (!target.isAlive()) {
            throw new IllegalStateException("사망한 참가자는 행동 대상으로 지정할 수 없습니다.");
        }

        Mafia_Role role = participant.getMafiaRole();

        boolean isMatched = switch (actionType) {
            case MAFIA_KILL -> role == Mafia_Role.MAFIA;
            case DOCTOR_HEAL -> role == Mafia_Role.DOCTOR;
            case POLICE_INVESTIGATE -> role == Mafia_Role.POLICE;
        };

        if (!isMatched) {
            throw new IllegalArgumentException(
                    "해당 직업은 이 밤 행동을 수행할 수 없습니다. 요청 액션: "
                            + actionType + ", 현재 직업: " + role);
        }
    }

    private void saveNightActionToStore(Long userId, MafiaNightActionRequestDto request) {
        Long roomId = request.getRoomId();

        nightActionStore.putIfAbsent(roomId, new ConcurrentHashMap<>());
        ConcurrentHashMap<Long, MafiaNightActionRequestDto> roomActions = nightActionStore.get(roomId);

        roomActions.put(userId, request);
    }

    @Override
    @Transactional
    public boolean calculateNightResult(Long roomId) {

        // 정산된 밤 수 (= 진행된 일수, 게임 기록용)
        nightsPlayed.merge(roomId, 1, Integer::sum);

        ConcurrentHashMap<Long, MafiaNightActionRequestDto> roomActions =
                nightActionStore.get(roomId);

        if (roomActions == null || roomActions.isEmpty()) {
            nightActionStore.remove(roomId);
            return false;
        }

        // 밤 도중 탈주한 사람이 남긴 행동(마피아 지목, 경찰 조사 등)은 무효
        Set<Long> aliveUsers = aliveUserIds(roomId);
        roomActions.keySet().removeIf(actorUserId -> !aliveUsers.contains(actorUserId));

        Long mafiaTargetId =
                determineMafiaTarget(roomActions);

        Long doctorTargetId =
                getDoctorTarget(roomActions);

        processPoliceInvestigation(roomActions);

        Long deadParticipantId =
                applyFinalSurvivalResult(
                        roomId,
                        mafiaTargetId,
                        doctorTargetId
                );

        // 밤 결과 전송
        String nightResultMessage;

        if (deadParticipantId != null) {

            GameParticipant deadParticipant =
                    gameParticipantRepository.findById(deadParticipantId)
                            .orElse(null);

            if (deadParticipant != null) {
                nightResultMessage =
                        "💀 " + deadParticipant.getUser().getNickname()
                                + "이(가) 밤에 사망했습니다.";
            } else {
                nightResultMessage = "오늘 밤은 아무도 사망하지 않았습니다.";
            }

        } else {
            nightResultMessage = "오늘 밤은 아무도 사망하지 않았습니다.";
        }

        String finalNightResultMessage = nightResultMessage;

        if (TransactionSynchronizationManager.isSynchronizationActive()) {

            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {

                        @Override
                        public void afterCommit() {
                            messagingTemplate.convertAndSend(
                                    "/sub/room/" + roomId + "/game",
                                    Map.of(
                                            "type", "NIGHT_RESULT",
                                            "message", finalNightResultMessage
                                    )
                            );
                        }
                    }
            );

        } else {

            // 혹시 트랜잭션 밖에서 호출되는 경우
            messagingTemplate.convertAndSend(
                    "/sub/room/" + roomId + "/game",
                    Map.of(
                            "type", "NIGHT_RESULT",
                            "message", finalNightResultMessage
                    )
            );
        }

        boolean gameEnded =
                checkGameEndCondition(roomId);

        nightActionStore.remove(roomId);

        return gameEnded;
    }

    private Long determineMafiaTarget(
            ConcurrentHashMap<Long, MafiaNightActionRequestDto> roomActions) {

        Map<Long, Integer> mafiaVoteCount = new HashMap<>();

        for (MafiaNightActionRequestDto action : roomActions.values()) {

            if (action.getActionType()
                    == MafiaNightActionRequestDto.ActionType.MAFIA_KILL) {

                mafiaVoteCount.put(
                        action.getTargetId(),
                        mafiaVoteCount.getOrDefault(action.getTargetId(), 0) + 1
                );
            }
        }

        if (mafiaVoteCount.isEmpty()) {
            return null;
        }

        int maxVotes = Collections.max(mafiaVoteCount.values());

        List<Long> maxVoteTargets = mafiaVoteCount.entrySet()
                .stream()
                .filter(entry -> entry.getValue() == maxVotes)
                .map(Map.Entry::getKey)
                .toList();

        if (maxVoteTargets.size() > 1) {
            return null;
        }

        return maxVoteTargets.get(0);
    }

    private Long getDoctorTarget(ConcurrentHashMap<Long, MafiaNightActionRequestDto> roomActions) {
        return roomActions.values().stream()
                .filter(action -> action.getActionType() == MafiaNightActionRequestDto.ActionType.DOCTOR_HEAL)
                .map(MafiaNightActionRequestDto::getTargetId)
                .findFirst()
                .orElse(null);
    }

    private void processPoliceInvestigation(ConcurrentHashMap<Long, MafiaNightActionRequestDto> roomActions) {
        roomActions.entrySet().stream()
                .filter(entry -> entry.getValue().getActionType() == MafiaNightActionRequestDto.ActionType.POLICE_INVESTIGATE)
                .forEach(entry -> {
                    Long policeUserId = entry.getKey();
                    MafiaNightActionRequestDto action = entry.getValue();
                    Long targetId = action.getTargetId();

                    GameParticipant targetParticipant = gameParticipantRepository.findById(targetId).orElse(null);

                    if (targetParticipant != null) {
                        boolean isMafia = (targetParticipant.getMafiaRole() == Mafia_Role.MAFIA);

                        String targetNickname = targetParticipant.getUser().getNickname();

                        PoliceInvestigationResultResponseDto responseDto =
                                new PoliceInvestigationResultResponseDto(targetId, targetNickname, isMafia);

                        // 조사한 경찰 본인에게만 개인 전송
                        messagingTemplate.convertAndSendToUser(
                                String.valueOf(policeUserId), "/queue/police", responseDto);

                        log.info("방 [{}] 경찰(유저ID: {}) 조사 완료 -> 대상: {} (마피아 여부: {})",
                                action.getRoomId(), policeUserId, targetNickname, isMafia);
                    }
                });
    }

    private Long applyFinalSurvivalResult(Long roomId, Long mafiaTargetId, Long doctorTargetId) {
        if (mafiaTargetId == null) {
            return null;
        }

        if (mafiaTargetId.equals(doctorTargetId)) {
            return null;
        }

        // 지목된 사람이 밤 도중 나갔거나(탈주=사망) 이미 사망했으면 아무도 죽지 않음
        // (기존: 이탈 시 행이 삭제되어 여기서 예외 -> 단계 타이머가 낮을 예약하지 못해 게임이 멈춤)
        GameParticipant targetParticipant =
                gameParticipantRepository.findById(mafiaTargetId).orElse(null);

        if (targetParticipant == null
                || !targetParticipant.getGameRoom().getId().equals(roomId)
                || !targetParticipant.isAlive()) {
            return null;
        }

        if (targetParticipant.getMafiaRole() == Mafia_Role.SOLDIER) {

            if (!targetParticipant.isSoldierShieldUsed()) {

                targetParticipant.useSoldierShield();

                // 공격받은 군인 본인에게만 개인 전송
                messagingTemplate.convertAndSendToUser(
                        String.valueOf(targetParticipant.getUser().getId()),
                        "/queue/soldier",
                        Map.of(
                                "type", "SOLDIER_SHIELD",
                                "message", "마피아(들)의 공격을 막았습니다."
                        )
                );

                return null;
            }
        }

        targetParticipant.die();
        recordDeath(roomId, targetParticipant.getId(), MafiaDeathCause.NIGHT_KILL);
        gameParticipantRepository.save(targetParticipant);
        return targetParticipant.getId();
    }

    // ==================================================================
    // 낮 투표 관련 구현 메서드
    // ===================================================================

    @Override
    public void processNominationVote(Long userId, MafiaVoteRequestDto request) {
        GameRoom room = findRoom(request.getRoomId());

        if (room.getGamePhase() != GamePhase.VOTE) {
            throw new IllegalStateException("지금은 1차 지목 투표 페이즈가 아닙니다.");
        }

        Long roomId = request.getRoomId();
        Long targetId = request.getTargetId();

        GameParticipant voter = gameParticipantRepository
                .findByGameRoomIdAndUserId(roomId, userId)
                .orElseThrow(() ->
                        new IllegalArgumentException("투표자를 찾을 수 없습니다: " + userId));

        GameParticipant target = gameParticipantRepository.findById(targetId)
                .orElseThrow(() ->
                        new IllegalArgumentException("지목된 대상을 찾을 수 없습니다: " + targetId));

        if (!target.getGameRoom().getId().equals(roomId)) {
            throw new IllegalArgumentException("해당 방의 참가자가 아닙니다.");
        }

        if (!target.isAlive()) {
            throw new IllegalStateException("이미 사망한 참가자는 지목할 수 없습니다.");
        }

        if (!voter.isAlive()) {
            throw new IllegalStateException("사망자는 투표할 수 없습니다.");
        }

        nominationVotes
                .computeIfAbsent(roomId, k -> new ConcurrentHashMap<>())
                .put(userId, targetId);
    }

    @Override
    public void processDefenseVote(Long userId, MafiaExecutionVoteRequestDto request) {
        GameRoom room = findRoom(request.getRoomId());
        if (room.getGamePhase() != GamePhase.DEFENSE) {
            throw new IllegalStateException("지금은 최후의 반론 찬반 투표 페이즈가 아닙니다.");
        }

        Long roomId = request.getRoomId();
        boolean isAgree = request.isAgree(); // true: 찬성(처형), false: 반대(생존)

        // voterId 대신 파라미터로 넘어온 userId 사용
        GameParticipant voter = gameParticipantRepository.findByGameRoomIdAndUserId(roomId, userId)
                .orElseThrow(() -> new IllegalArgumentException("투표자를 찾을 수 없습니다: " + userId));

        if (!voter.isAlive()) {
            throw new IllegalStateException("사망자는 투표할 수 없습니다.");
        }

        defenseVotes
                .computeIfAbsent(roomId, k -> new ConcurrentHashMap<>())
                .put(userId, isAgree);
    }

    @Override
    public boolean calculateDayResult(Long roomId) {
        GameRoom room = findRoom(roomId);

        if (room.getGamePhase() == GamePhase.VOTE) {
            return processNominationResult(roomId);
        } else if (room.getGamePhase() == GamePhase.DEFENSE) {
            return processDefenseResult(roomId);
        }

        return false;
    }

    @Override
    @Transactional
    public boolean checkGameEndCondition(Long roomId) {

        GameRoom room = findRoom(roomId);

        // 이미 끝난 판이면 다시 판정·저장·방송하지 않음 (한 판이 두 번 기록되는 것 방지)
        if (room.getRoomStatus() == RoomStatus.END) {
            return true;
        }

        List<GameParticipant> participants =
                gameParticipantRepository.findByGameRoomIdWithUser(roomId);

        // 살아있는 마피아 수
        long aliveMafiaCount = participants.stream()
                .filter(GameParticipant::isAlive)
                .filter(p -> p.getMafiaRole() == Mafia_Role.MAFIA)
                .count();

        // 전체 생존자 수
        long totalAliveCount = participants.stream()
                .filter(GameParticipant::isAlive)
                .count();

        // 살아있는 시민 팀 수
        long aliveCitizenCount =
                totalAliveCount - aliveMafiaCount;

        boolean isEnd = false;

        String winner = null;
        String message = null;

        if (aliveMafiaCount == 0) {

            isEnd = true;
            winner = "CITIZEN";
            message = "시민 팀이 승리했습니다.";

            log.info(
                    "방 [{}] 게임 종료: 시민 팀 승리",
                    roomId
            );

        } else if (aliveMafiaCount >= aliveCitizenCount) {

            isEnd = true;
            winner = "MAFIA";
            message = "마피아 팀이 승리했습니다.";

            log.info(
                    "방 [{}] 게임 종료: 마피아 팀 승리",
                    roomId
            );
        }

        if (!isEnd) {
            return false;
        }

        // ============================
        // 게임 종료 상태 변경
        // ============================

        room.updateStatus(RoomStatus.END);
        room.updatePhase(GamePhase.END);

        gameRoomRepository.save(room);

        // 게임 기록 저장 (종료 상태와 같은 트랜잭션, 탈주자 포함 전원)
        mafiaRecordService.recordGameEnd(room, participants, MafiaTeam.valueOf(winner),
                deathCauses.getOrDefault(roomId, new ConcurrentHashMap<>()), nightsPlayed.getOrDefault(roomId, 0));

        // 친구 목록 표시: 게임 중 -> 방 입장 (탈주자는 이미 방을 떠났으므로 제외)
        userActivityService.backToRoom(
                participants.stream()
                        .filter(p -> !p.isLeftGame())
                        .map(p -> p.getUser().getId())
                        .toList(),
                roomId
        );

        // 게임이 끝났으니 탈주자 행 정리 (결과 화면에는 아래 results 로 함께 표시)
        room.getParticipants().removeIf(GameParticipant::isLeftGame);


        // ============================
        // 최종 참가자 결과 생성
        // ============================

        List<Map<String, Object>> results =
                participants.stream()
                        .map(participant -> {

                            Map<String, Object> result =
                                    new HashMap<>();

                            result.put(
                                    "participantId",
                                    participant.getId()
                            );

                            result.put(
                                    "nickname",
                                    participant.getUser().getNickname()
                            );

                            result.put(
                                    "role",
                                    participant.getMafiaRole()
                            );

                            result.put(
                                    "alive",
                                    participant.isAlive()
                            );

                            result.put("left", participant.isLeftGame());

                            result.put(
                                    "score",
                                    participant.getCurrentScore()
                            );

                            return result;
                        })
                        .toList();


        // ============================
        // 게임 종료 결과 전송
        // ============================

        Map<String, Object> gameEndMessage = Map.of(
                "gamePhase", GamePhase.END,
                "winner", winner,
                "message", message,
                "results", results
        );

        if (TransactionSynchronizationManager.isSynchronizationActive()) {

            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {

                        @Override
                        public void afterCommit() {
                            messagingTemplate.convertAndSend(
                                    "/sub/room/" + roomId + "/game-end",
                                    gameEndMessage
                            );
                        }
                    }
            );

        } else {

            messagingTemplate.convertAndSend(
                    "/sub/room/" + roomId + "/game-end",
                    gameEndMessage
            );
        }

        return true;
    }

    @Override
    public boolean hasExecutionTarget(Long roomId) {
        return executionTargets.containsKey(roomId);
    }

    @Override
    public boolean isExecutionTarget(Long roomId, Long participantId) {
        Long targetId = executionTargets.get(roomId);

        return targetId != null && targetId.equals(participantId);
    }

    @Override
    public void resetGameData(Long roomId) {

        nightActionStore.remove(roomId);
        nominationVotes.remove(roomId);
        executionTargets.remove(roomId);
        defenseVotes.remove(roomId);
        deathCauses.remove(roomId);
        nightsPlayed.remove(roomId);
    }

    private void recordDeath(Long roomId, Long participantId, MafiaDeathCause cause) {
        deathCauses.computeIfAbsent(roomId, k -> new ConcurrentHashMap<>()).put(participantId, cause);
    }

    // ==================================================================
    // 내부 정산 헬퍼 메서드
    // ===================================================================

    private boolean processNominationResult(Long roomId) {
        ConcurrentHashMap<Long, Long> roomVotes = nominationVotes.remove(roomId);

        // 투표 이후 탈주한 투표자의 표, 탈주한 사람을 지목한 표는 무효
        if (roomVotes != null) {
            List<GameParticipant> participants = gameParticipantRepository.findByGameRoomIdWithUser(roomId);
            Set<Long> aliveUsers = aliveUserIds(participants);
            Set<Long> aliveParticipants = participants.stream()
                    .filter(GameParticipant::isAlive)
                    .map(GameParticipant::getId)
                    .collect(Collectors.toSet());
            roomVotes.entrySet().removeIf(vote ->
                    !aliveUsers.contains(vote.getKey()) || !aliveParticipants.contains(vote.getValue()));
        }

        if (roomVotes == null || roomVotes.isEmpty()) {
            log.info("방 [{}] 접수된 투표 없음.", roomId);
            return false;
        }

        Map<Long, Integer> voteCounts = new HashMap<>();
        for (Long targetId : roomVotes.values()) {
            voteCounts.put(targetId, voteCounts.getOrDefault(targetId, 0) + 1);
        }

        Long electedTargetId = null;
        int maxVotes = -1;
        boolean isTie = false;

        for (Map.Entry<Long, Integer> entry : voteCounts.entrySet()) {
            Long targetId = entry.getKey();
            int count = entry.getValue();

            if (count > maxVotes) {
                maxVotes = count;
                electedTargetId = targetId;
                isTie = false;
            } else if (count == maxVotes) {
                isTie = true;
            }
        }

        if (isTie || electedTargetId == null) {
            log.info("방 [{}] 최다 득표자 동률 발생 또는 표 없음.", roomId);

            messagingTemplate.convertAndSend(
                    "/sub/room/" + roomId + "/game",
                    Map.of(
                            "type", "VOTE_TIE",
                            "message", "투표 결과 동률입니다. 아무도 처형되지 않습니다."
                    )
            );

            return false;
        }

        GameParticipant target =
                gameParticipantRepository.findByIdWithUser(electedTargetId).orElse(null);

        if (target == null || !target.isAlive()) {
            return false;
        }

        executionTargets.put(roomId, electedTargetId);

        String nickname =
                target.getUser().getNickname();

        messagingTemplate.convertAndSend(
                "/sub/room/" + roomId + "/game",
                Map.of(
                        "type", "DEFENSE_START",
                        "targetParticipantId", electedTargetId,
                        "message",
                        nickname + "님의 최후 반론 시간입니다."
                )
        );
        return true;
    }

    private boolean processDefenseResult(Long roomId) {

        ConcurrentHashMap<Long, Boolean> roomVotes =
                defenseVotes.remove(roomId);

        Long targetParticipantId =
                executionTargets.remove(roomId);

        if (targetParticipantId == null) {
            return false;
        }

        GameParticipant target =
                gameParticipantRepository.findByIdWithUser(targetParticipantId)
                        .orElse(null);

        // 최후 변론 도중 처형 후보가 나갔으면(탈주=사망) 찬반 결과 없이 넘어감
        if (target == null || !target.isAlive()) {
            return false;
        }

        int agreeCount = 0;
        int disagreeCount = 0;

        if (roomVotes != null) {
            for (Boolean agree : roomVotes.values()) {
                if (Boolean.TRUE.equals(agree)) {
                    agreeCount++;
                } else {
                    disagreeCount++;
                }
            }
        }

        String executionMessage;

        if (agreeCount > disagreeCount) {

            target.die();
            recordDeath(roomId, target.getId(), MafiaDeathCause.EXECUTION);
            gameParticipantRepository.save(target);

            executionMessage =
                    "⚖ " + target.getUser().getNickname()
                            + "이(가) 처형되었습니다.";

        } else {

            executionMessage =
                    "⚖ " + target.getUser().getNickname()
                            + "은(는) 처형되지 않았습니다.";
        }

        String finalExecutionMessage = executionMessage;

        if (TransactionSynchronizationManager.isSynchronizationActive()) {

            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {

                        @Override
                        public void afterCommit() {
                            messagingTemplate.convertAndSend(
                                    "/sub/room/" + roomId + "/game",
                                    Map.of(
                                            "type", "EXECUTION_RESULT",
                                            "message", finalExecutionMessage
                                    )
                            );
                        }
                    }
            );

        } else {

            messagingTemplate.convertAndSend(
                    "/sub/room/" + roomId + "/game",
                    Map.of(
                            "type", "EXECUTION_RESULT",
                            "message", finalExecutionMessage
                    )
            );
        }

        return checkGameEndCondition(roomId);
    }

    /**
     * 진행 중인 게임에서 누가 나갔을 때(탈주) 즉시 승패 판정.
     * 기존: 판정은 밤·투표 정산 때만 해서, 시민 2명이 나가 마피아 1 : 경찰 1 이 돼도 단계가 끝날 때까지 게임이 계속됐다.
     * 승리 조건(마피아 0명 / 마피아 >= 시민팀)은 그대로 두고 판정 시점만 추가한다.
     */
    @Override
    @Transactional
    public boolean handleParticipantLeft(Long roomId) {
        GameRoom room = gameRoomRepository.findById(roomId).orElse(null);
        if (room == null || room.getRoomStatus() != RoomStatus.PLAYING) {
            return false;
        }
        return checkGameEndCondition(roomId);
    }

    private Set<Long> aliveUserIds(Long roomId) {
        return aliveUserIds(gameParticipantRepository.findByGameRoomIdWithUser(roomId));
    }

    private static Set<Long> aliveUserIds(List<GameParticipant> participants) {
        return participants.stream()
                .filter(GameParticipant::isAlive)
                .map(p -> p.getUser().getId())
                .collect(Collectors.toSet());
    }

    private GameRoom findRoom(Long roomId) {
        return gameRoomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("방을 찾을 수 없습니다: " + roomId));
    }
}