package son.suck.muzik.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 내 정보: 마피아 통계. roles 는 직업 5개가 항상 모두 들어 있고,
 * 해본 적 없는 직업은 plays = 0, winRate = null (화면에서 "-").
 */
@Getter
@AllArgsConstructor
public class MafiaStatsResponseDto {
    private long totalGames;
    private long winCount;
    private double winRate;
    private int leaves;
    private List<RoleStat> roles;

    @Getter
    @AllArgsConstructor
    public static class RoleStat {
        private String role;
        private int plays;
        private int wins;
        private int survived;
        private Double winRate;
    }
}
