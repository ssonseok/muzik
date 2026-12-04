package son.suck.muzik.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 내 정보: 라이어 통계. 모드 3개와 각 모드의 역할 칸이 항상 모두 들어 있고,
 * 해본 적 없는 칸은 plays = 0, winRate = null (화면에서 "-").
 */
@Getter
@AllArgsConstructor
public class LiarStatsResponseDto {
    private long totalGames;
    private long winCount;
    private double winRate;
    private int leaves;
    private List<ModeStat> modes;

    @Getter
    @AllArgsConstructor
    public static class ModeStat {
        private String mode;
        private String modeName;
        private List<RoleStat> roles;
    }

    @Getter
    @AllArgsConstructor
    public static class RoleStat {
        private String role;
        private String roleName;
        private int plays;
        private int wins;
        private Double winRate;
    }
}
