package son.suck.muzik.service;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.ChatMessageDto;
import son.suck.muzik.repository.*;
import son.suck.muzik.session.GameSession;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GamePlayServiceImpl implements GamePlayService {

    private final GameRoomRepository gameRoomRepository;
    private final GameParticipantRepository gameParticipantRepository;
    private final UsersRepository usersRepository;
    private final MusicRepository musicRepository;
    private final MuzikRecordService muzikRecordService;
    private final ApplicationEventPublisher eventPublisher;

    private final Map<Long, GameSession> activeGames = new ConcurrentHashMap<>();


    /**
     * 유저 입장 ->게임 도중에 참가할지말지 고민중
     */
    @Override
    @Transactional(readOnly = true)
    public ChatMessageDto processEnter(ChatMessageDto message) {
        GameRoom gameRoom = gameRoomRepository.findById(message.getRoomId())
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 방입니다."));

        // senderId는 컨트롤러가 JWT 세션 값으로 채워준 신뢰할 수 있는 값
        GameParticipant participant = findParticipant(gameRoom, message.getSenderId());
        Users user = participant.getUser();

        // DB 저장은 enterRoom에서 이미 끝났으므로, 현재 최신 인원수만 가져와서 메시지 생성
        int currentCount = gameRoom.getParticipants().size();

        message.setType("ENTER");
        message.setSender(user.getNickname());
        message.setMessage(user.getNickname() + "님이 입장하셨습니다. [" + currentCount + "/" + gameRoom.getMaxPlayers() + "]");

        return message;
    }

    /**
     * 게임 시작 -> 방장만 가능, 이미 진행 중이면 거부
     */
    @Override
    @Transactional
    public ChatMessageDto processStart(ChatMessageDto message) {
        GameRoom gameRoom = gameRoomRepository.findById(message.getRoomId())
                .orElseThrow(() -> new IllegalArgumentException("방을 찾을 수 없습니다."));

        GameParticipant requester = findParticipant(gameRoom, message.getSenderId());
        if (!requester.isHost()) {
            message.setType("TALK");
            message.setMessage("방장만 게임을 시작할 수 있습니다.");
            return message;
        }

        if (gameRoom.getRoomStatus() == RoomStatus.PLAYING) {
            message.setType("TALK");
            message.setMessage("이미 게임이 진행 중입니다.");
            return message;
        }

        gameRoom.updateStatus(RoomStatus.PLAYING);

        List<Music> quizSet = musicRepository.findRandomQuizSet(
                gameRoom.getGenre(),
                gameRoom.getStartYear(),
                gameRoom.getEndYear(),
                gameRoom.getMusicCount()
        );

        if (quizSet.isEmpty()) {
            throw new IllegalStateException("선택한 조건에 맞는 음악이 DB에 없습니다.");
        }

        gameRoom.getParticipants().forEach(GameParticipant::resetScore);

        gameRoom.getParticipants().forEach(participant -> {
            UserStatus status = participant.getUser().getUserStatus();
            if (status != null) {
                status.updatePlaying();
            }
        });
        publishActivityChanged(gameRoom);

        GameSession gameSession = new GameSession(quizSet);
        activeGames.put(gameRoom.getId(), gameSession);

        Music firstMusic = gameSession.getCurrentMusic();

        message.setType("START");
        message.setRound(1);
        message.setYoutubeId(firstMusic.getYoutubeId());
        message.setMessage("게임이 시작되었습니다! (1/" + quizSet.size() + " 라운드)");

        return message;
    }

    /**
     * 실시간 채팅 정답 검증 및 자동 다음 라운드/종료 처리
     */
    @Override
    @Transactional
    public ChatMessageDto checkAnswer(ChatMessageDto message) {
        GameRoom gameRoom = gameRoomRepository.findById(message.getRoomId())
                .orElseThrow(() -> new IllegalArgumentException("방을 찾을 수 없습니다."));

        // 게임 진행 중이 아니면 일반 채팅 처리
        if (gameRoom.getRoomStatus() != RoomStatus.PLAYING) {
            message.setType("TALK");
            return message;
        }

        GameSession session = activeGames.get(gameRoom.getId());
        if (session == null) {
            message.setType("TALK");
            return message;
        }

        Music currentMusic = session.getCurrentMusic();
        String correctAnswer = normalizeAnswer(currentMusic.getTitle());
        String userSubmit = normalizeAnswer(message.getMessage());

        // 정답을 맞춘 경우
        if (!userSubmit.isEmpty() && correctAnswer.equals(userSubmit)) {

            // 닉네임이 아닌 userId 기준으로 점수 부여
            findParticipant(gameRoom, message.getSenderId()).addScore(10);
            session.recordCorrect(message.getSenderId());

            // 다음 라운드가 남아있는 경우
            if (session.hasNextRound()) {
                session.nextRound();
                Music nextMusic = session.getCurrentMusic();

                message.setType("ANSWER_AND_NEXT");

                message.setRound(session.getCurrentRound() + 1);
                message.setYoutubeId(nextMusic.getYoutubeId());

                message.setMessage("[" + message.getSender() + "] 정답! 정답은 '" + currentMusic.getTitle() + "' (" + currentMusic.getArtist() + ") 이었습니다!\n"
                        + "다음 라운드(" + (session.getCurrentRound() + 1) + "라운드) 시작!");
            }
            //모든 문제를 맞춰서 게임이 완전히 끝난 경우
            else {
                if (!endGame(gameRoom, session)) {
                    message.setType("TALK");
                    return message;
                }
                message.setType("GAME_END");
                message.setYoutubeId(null);
                message.setMessage("모든 문제를 맞췄습니다! 게임이 종료됩니다.\n[최종 순위] -> " + scoreBoard(gameRoom));
            }
        } else {
            // 정답이 아니면 일반 채팅으로 처리
            message.setType("TALK");
        }

        return message;
    }

    private GameParticipant findParticipant(GameRoom gameRoom, Long userId) {
        return gameRoom.getParticipants().stream()
                .filter(p -> p.getUser().getId().equals(userId))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("해당 방의 참가자가 아닙니다."));
    }

    private String normalizeAnswer(String input) {
        if (input == null) return "";
        return input.replaceAll("[^a-zA-Z0-9가-힣]", "").toLowerCase();
    }

    /**
     * 라운드 Skip 로직
     */
    @Override
    @Transactional
    public ChatMessageDto processSkip(ChatMessageDto message) {
        GameRoom gameRoom = gameRoomRepository.findById(message.getRoomId())
                .orElseThrow(() -> new IllegalArgumentException("방을 찾을 수 없습니다."));

        GameSession session = activeGames.get(gameRoom.getId());
        if (session == null || gameRoom.getRoomStatus() != RoomStatus.PLAYING) {
            message.setType("TALK");
            message.setMessage("현재 진행 중인 게임이 없습니다.");
            return message;
        }

        String sender = message.getSender();

        // 스킵 투표 등록 (userId 기준)
        boolean isNewVote = session.addSkipVote(message.getSenderId());
        if (!isNewVote) {
            message.setType("TALK");
            message.setMessage(sender + "님은 이미 스킵에 투표하셨습니다.");
            return message;
        }

        int currentVotes = session.getSkipVoteCount();
        int totalParticipants = gameRoom.getParticipants().size();

        int requiredVotes = (totalParticipants + 1) / 2;

        if (currentVotes < requiredVotes) {
            message.setType("TALK");
            message.setMessage(sender + "님이 스킵에 투표하셨습니다. (" + currentVotes + "/" + requiredVotes + "명 찬성)");
            return message;
        }

        Music skippedMusic = session.getCurrentMusic();

        if (session.hasNextRound()) {
            session.nextRound();
            Music nextMusic = session.getCurrentMusic();

            message.setType("SKIP_AND_NEXT");

            message.setRound(session.getCurrentRound() + 1);
            message.setYoutubeId(nextMusic.getYoutubeId());

            message.setMessage("과반수 찬성으로 스킵되었습니다! 원곡: '" + skippedMusic.getTitle() + "' (" + skippedMusic.getArtist() + ")\n"
                    + "다음 라운드(" + (session.getCurrentRound() + 1) + "라운드) 시작!");
        } else {
            // 마지막 곡에서 스킵된 경우 게임 종료 처리
            if (!endGame(gameRoom, session)) {
                message.setType("TALK");
                message.setMessage("현재 진행 중인 게임이 없습니다.");
                return message;
            }
            message.setType("GAME_END");
            message.setYoutubeId(null);
            message.setMessage("마지막 곡이 스킵되어 게임이 종료되었습니다!\n[최종 순위] -> " + scoreBoard(gameRoom));
        }

        return message;
    }

    /**
     * 게임 도중 모두 나가 방이 삭제된 경우, 정상 종료 경로(마지막 곡/스킵)를 거치지 않으므로
     * 진행 중 게임이 메모리에 계속 남는다 -> 방 삭제 이벤트에서 호출해 정리
     */
    @Override
    public void closeGame(Long roomId) {
        activeGames.remove(roomId);
    }

    /** 진행 중인 게임 수 (테스트·모니터링용) */
    int activeGameCount() {
        return activeGames.size();
    }

    /** 지금 출제 중인 곡 제목 (테스트용) */
    String currentMusicTitle(Long roomId) {
        return activeGames.get(roomId).getCurrentMusic().getTitle();
    }

    /**
     * 게임 종료: 기록 저장 + 방을 대기 상태로 + 참가자 상태를 '방 안'으로.
     * 진행 중 게임 목록에서 이 세션을 꺼내는 데 성공한 요청만 종료 처리한다.
     * (마지막 곡에 정답·스킵이 거의 동시에 들어와도 기록은 한 번만 남는다)
     *
     * @return 이번 호출이 게임을 끝냈으면 true, 이미 다른 요청이 끝낸 게임이면 false
     */
    private boolean endGame(GameRoom gameRoom, GameSession session) {
        if (!activeGames.remove(gameRoom.getId(), session)) {
            return false;
        }

        muzikRecordService.recordGameEnd(gameRoom, session);

        gameRoom.updateStatus(RoomStatus.WAITING);
        gameRoom.getParticipants().forEach(participant -> {
            UserStatus status = participant.getUser().getUserStatus();
            if (status != null) {
                status.updateInRoom(gameRoom.getId());
            }
        });
        publishActivityChanged(gameRoom);
        return true;
    }

    /** 참가자들의 상태(게임 중/방 안)가 바뀌었음을 친구 패널에 알린다 (커밋 후 전송) */
    private void publishActivityChanged(GameRoom gameRoom) {
        eventPublisher.publishEvent(new UserActivityChangedEvent(
                gameRoom.getParticipants().stream().map(p -> p.getUser().getId()).toList()));
    }

    private String scoreBoard(GameRoom gameRoom) {
        return gameRoom.getParticipants().stream()
                .sorted((p1, p2) -> Integer.compare(p2.getCurrentScore(), p1.getCurrentScore()))
                .map(p -> "[" + p.getUser().getNickname() + ": " + p.getCurrentScore() + "점]")
                .collect(Collectors.joining(", "));
    }
}