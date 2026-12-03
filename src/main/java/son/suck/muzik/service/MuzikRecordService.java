package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.*;
import son.suck.muzik.repository.*;
import son.suck.muzik.session.GameSession;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 끝난 노래 퀴즈 게임을 기록한다 (공통 game_record·game_record_player + 노래 퀴즈 상세) + 누적 통계 갱신
 * (공통 user_game_stats: 판수·1위 횟수 / muzik_user_stats: 점수·정답률 / muzik_genre_stats: 장르별 정답률).
 * 마지막 곡 정답/스킵 처리와 같은 트랜잭션에서 호출된다.
 *
 * 규칙
 * - 순위는 점수 내림차순, 동점은 같은 순위 (1, 1, 3)
 * - 1위(공동 포함)면 WIN. 단 0점 1위는 아무도 못 맞힌 판이므로 LOSE
 * - 게임 도중 나간 사람은 참가자에서 이미 빠져 있으므로 기록되지 않는다
 */
@Service
@RequiredArgsConstructor
public class MuzikRecordService {

    private final GameRecordRepository gameRecordRepository;
    private final MuzikRecordDetailRepository detailRepository;
    private final MuzikPlayerResultRepository playerResultRepository;
    private final UserGameStatsRepository userGameStatsRepository;
    private final MuzikUserStatsRepository userStatsRepository;
    private final MuzikGenreStatsRepository genreStatsRepository;

    @Transactional
    public GameRecord recordGameEnd(GameRoom room, GameSession session) {
        List<GameParticipant> participants = room.getParticipants();

        GameRecord record = GameRecord.builder()
                .gameType(room.getRoomType())
                .roomId(room.getId())
                .playerCount(participants.size())
                .endedAt(LocalDateTime.now())
                .build();

        List<GameRecordPlayer> rows = participants.stream()
                .map(p -> record.addPlayer(p.getUser(), resultOf(p.getCurrentScore(), rankOf(p, participants))))
                .toList();
        gameRecordRepository.save(record);

        for (int i = 0; i < participants.size(); i++) {
            GameParticipant p = participants.get(i);
            playerResultRepository.save(MuzikPlayerResult.builder()
                    .recordPlayer(rows.get(i))
                    .score(p.getCurrentScore())
                    .correctCount(session.correctCountOf(p.getUser().getId()))
                    .ranking(rankOf(p, participants))
                    .build());
        }

        // 누적 통계 반영 (같은 트랜잭션, DB 에서 원자적 증가)
        int musicCount = session.getMusicCount();
        for (int i = 0; i < participants.size(); i++) {
            GameParticipant p = participants.get(i);
            Long userId = p.getUser().getId();
            int correct = session.correctCountOf(userId);
            int win = rows.get(i).getResult() == GameResult.WIN ? 1 : 0;
            userGameStatsRepository.increment(userId, room.getRoomType().name(), win, 0);
            userStatsRepository.increment(userId, p.getCurrentScore(), correct, musicCount);
            genreStatsRepository.increment(userId, room.getGenre(), correct, musicCount);
        }

        detailRepository.save(MuzikRecordDetail.builder()
                .record(record)
                .genre(room.getGenre())
                .musicCount(musicCount)
                .startYear(room.getStartYear())
                .endYear(room.getEndYear())
                .build());

        return record;
    }

    /** 동점은 같은 순위: 나보다 점수가 높은 사람 수 + 1 */
    static int rankOf(GameParticipant participant, List<GameParticipant> participants) {
        int higher = (int) participants.stream()
                .filter(other -> other.getCurrentScore() > participant.getCurrentScore())
                .count();
        return higher + 1;
    }

    static GameResult resultOf(int score, int rank) {
        return rank == 1 && score > 0 ? GameResult.WIN : GameResult.LOSE;
    }
}
