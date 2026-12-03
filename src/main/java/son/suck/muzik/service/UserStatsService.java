package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.MuzikGenreStats;
import son.suck.muzik.domain.MuzikUserStats;
import son.suck.muzik.domain.RoomType;
import son.suck.muzik.domain.UserGameStats;
import son.suck.muzik.dto.UserStatsResponseDto;
import son.suck.muzik.dto.UserStatsResponseDto.GenreStat;
import son.suck.muzik.repository.MuzikGenreStatsRepository;
import son.suck.muzik.repository.MuzikUserStatsRepository;
import son.suck.muzik.repository.UserGameStatsRepository;

import java.util.Comparator;
import java.util.List;

/**
 * 내 정보 조회. 원본 기록(game_record_player 등)을 집계하지 않고 누적 통계 테이블을 한 행씩 읽는다
 * (판수·1위: user_game_stats / 점수·정답률: muzik_user_stats / 장르별: muzik_genre_stats → 쿼리 3개).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserStatsService {

    private final UserGameStatsRepository gameStatsRepository;
    private final MuzikUserStatsRepository muzikStatsRepository;
    private final MuzikGenreStatsRepository genreStatsRepository;

    public UserStatsResponseDto getMuzikStats(Long userId) {
        UserGameStats games = gameStatsRepository.findByUserIdAndGameType(userId, RoomType.muzik).orElse(null);
        MuzikUserStats stats = muzikStatsRepository.findByUserId(userId).orElse(null);

        long plays = games == null ? 0 : games.getPlays();
        long wins = games == null ? 0 : games.getWins();
        int correct = stats == null ? 0 : stats.getCorrectCount();
        int musicCount = stats == null ? 0 : stats.getMusicCount();

        List<GenreStat> genres = genreStatsRepository.findByUserId(userId).stream()
                .sorted(Comparator.comparingInt(MuzikGenreStats::getPlays).reversed()
                        .thenComparing(MuzikGenreStats::getGenre))
                .map(g -> new GenreStat(g.getGenre(), g.getPlays(), g.getCorrectCount(), g.getMusicCount(),
                        UserStatsResponseDto.percent(g.getCorrectCount(), g.getMusicCount())))
                .toList();

        return new UserStatsResponseDto(
                plays,
                wins,
                plays == 0 ? 0.0 : UserStatsResponseDto.percent(wins, plays),
                stats == null ? 0 : stats.getBestScore(),
                correct,
                musicCount,
                UserStatsResponseDto.percent(correct, musicCount),
                genres);
    }
}
