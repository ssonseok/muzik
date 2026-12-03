package son.suck.muzik.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 내 정보: 노래 퀴즈 통계.
 * totalGames/winCount/winRate/maxScore 는 기존 응답과 같은 이름을 유지한다.
 * accuracy(정답률)는 출제 곡 수를 아는 판이 하나도 없으면 null (화면에서 "-").
 */
@Getter
@AllArgsConstructor
public class UserStatsResponseDto {
    private long totalGames;
    private long winCount;
    private double winRate;
    private int maxScore;

    private int correctCount;
    private int musicCount;
    private Double accuracy;
    private List<GenreStat> genres;

    @Getter
    @AllArgsConstructor
    public static class GenreStat {
        private String genre;
        private int plays;
        private int correctCount;
        private int musicCount;
        private Double accuracy;
    }

    /** 퍼센트 (소수점 첫째 자리 반올림). 분모가 0 이면 null = 계산할 수 없음 */
    public static Double percent(long part, long total) {
        if (total <= 0) {
            return null;
        }
        return Math.round((double) part / total * 1000.0) / 10.0;
    }
}
