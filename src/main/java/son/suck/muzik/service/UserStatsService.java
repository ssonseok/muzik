package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.LiarMode;
import son.suck.muzik.domain.LiarRole;
import son.suck.muzik.domain.LiarRoleStats;
import son.suck.muzik.domain.Mafia_Role;
import son.suck.muzik.domain.MafiaRoleStats;
import son.suck.muzik.domain.MuzikGenreStats;
import son.suck.muzik.domain.MuzikUserStats;
import son.suck.muzik.domain.RoomType;
import son.suck.muzik.domain.UserGameStats;
import son.suck.muzik.dto.LiarStatsResponseDto;
import son.suck.muzik.dto.MafiaStatsResponseDto;
import son.suck.muzik.dto.UserStatsResponseDto;
import son.suck.muzik.dto.UserStatsResponseDto.GenreStat;
import son.suck.muzik.repository.LiarRoleStatsRepository;
import son.suck.muzik.repository.MafiaRoleStatsRepository;
import son.suck.muzik.repository.MuzikGenreStatsRepository;
import son.suck.muzik.repository.MuzikUserStatsRepository;
import son.suck.muzik.repository.UserGameStatsRepository;

import java.util.Comparator;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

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
    private final MafiaRoleStatsRepository roleStatsRepository;
    private final LiarRoleStatsRepository liarRoleStatsRepository;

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

    public MafiaStatsResponseDto getMafiaStats(Long userId) {
        UserGameStats games = gameStatsRepository.findByUserIdAndGameType(userId, RoomType.mafia).orElse(null);
        Map<Mafia_Role, MafiaRoleStats> byRole = roleStatsRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(MafiaRoleStats::getRole, Function.identity()));

        List<MafiaStatsResponseDto.RoleStat> roles = Arrays.stream(Mafia_Role.values())
                .map(role -> {
                    MafiaRoleStats s = byRole.get(role);
                    int plays = s == null ? 0 : s.getPlays();
                    int wins = s == null ? 0 : s.getWins();
                    return new MafiaStatsResponseDto.RoleStat(role.name(), plays, wins,
                            s == null ? 0 : s.getSurvived(), UserStatsResponseDto.percent(wins, plays));
                })
                .toList();

        long plays = games == null ? 0 : games.getPlays();
        long wins = games == null ? 0 : games.getWins();
        return new MafiaStatsResponseDto(plays, wins,
                plays == 0 ? 0.0 : UserStatsResponseDto.percent(wins, plays),
                games == null ? 0 : games.getLeaves(), roles);
    }

    public LiarStatsResponseDto getLiarStats(Long userId) {
        UserGameStats games = gameStatsRepository.findByUserIdAndGameType(userId, RoomType.liar).orElse(null);
        Map<String, LiarRoleStats> byKey = liarRoleStatsRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(s -> s.getMode() + ":" + s.getRole(), Function.identity()));

        List<LiarStatsResponseDto.ModeStat> modes = Arrays.stream(LiarMode.values())
                .map(mode -> new LiarStatsResponseDto.ModeStat(mode.name(), mode.getDisplayName(),
                        mode.statRoles().stream().map(role -> roleStat(mode, role, byKey.get(mode + ":" + role))).toList()))
                .toList();

        long plays = games == null ? 0 : games.getPlays();
        long wins = games == null ? 0 : games.getWins();
        return new LiarStatsResponseDto(plays, wins,
                plays == 0 ? 0.0 : UserStatsResponseDto.percent(wins, plays),
                games == null ? 0 : games.getLeaves(), modes);
    }

    private static LiarStatsResponseDto.RoleStat roleStat(LiarMode mode, LiarRole role, LiarRoleStats stats) {
        int plays = stats == null ? 0 : stats.getPlays();
        int wins = stats == null ? 0 : stats.getWins();
        return new LiarStatsResponseDto.RoleStat(role.name(), mode.roleLabel(role), plays, wins,
                UserStatsResponseDto.percent(wins, plays));
    }
}
