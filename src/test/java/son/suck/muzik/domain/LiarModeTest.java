package son.suck.muzik.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 라이어 게임 모드 규칙 (역할 구성·카드·판정) */
class LiarModeTest {

    @Test
    @DisplayName("일반·바보: 라이어 1명 + 시민 / 스파이: 라이어 1 + 스파이 1 + 시민")
    void roles() {
        assertThat(LiarMode.NORMAL.roles(3)).containsExactlyInAnyOrder(LiarRole.LIAR, LiarRole.CITIZEN, LiarRole.CITIZEN);
        assertThat(LiarMode.FOOL.roles(4)).filteredOn(r -> r == LiarRole.LIAR).hasSize(1);
        assertThat(LiarMode.SPY.roles(6))
                .containsOnlyOnce(LiarRole.LIAR, LiarRole.SPY)
                .filteredOn(r -> r == LiarRole.CITIZEN).hasSize(4);
    }

    @Test
    @DisplayName("최소 인원: 일반·바보 3명, 스파이 5명")
    void minPlayers() {
        assertThatThrownBy(() -> LiarMode.NORMAL.roles(2)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> LiarMode.SPY.roles(4))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("5명");
        assertThat(LiarMode.SPY.roles(5)).hasSize(5);
    }

    @Test
    @DisplayName("일반: 라이어는 카테고리만 + 라이어 안내, 시민은 제시어")
    void normalCards() {
        LiarCard liar = LiarMode.NORMAL.cardFor(LiarRole.LIAR, "음식", "김치찌개", null);
        LiarCard citizen = LiarMode.NORMAL.cardFor(LiarRole.CITIZEN, "음식", "김치찌개", null);

        assertThat(liar.word()).isNull();
        assertThat(liar.category()).isEqualTo("음식");
        assertThat(liar.notice()).contains("라이어");
        assertThat(citizen).isEqualTo(new LiarCard("음식", "김치찌개", null));
    }

    @Test
    @DisplayName("바보: 바보 카드는 시민 카드와 모양이 같고(안내 없음) 제시어만 다르다 -> 자기가 바보인 줄 모른다")
    void foolCardLooksLikeCitizen() {
        LiarCard fool = LiarMode.FOOL.cardFor(LiarRole.LIAR, "음식", "김치찌개", "된장찌개");
        LiarCard citizen = LiarMode.FOOL.cardFor(LiarRole.CITIZEN, "음식", "김치찌개", "된장찌개");

        assertThat(fool).isEqualTo(new LiarCard("음식", "된장찌개", null));
        assertThat(citizen).isEqualTo(new LiarCard("음식", "김치찌개", null));
        assertThat(LiarMode.FOOL.needsFoolWord()).isTrue();
        assertThat(LiarMode.NORMAL.needsFoolWord()).isFalse();
    }

    @Test
    @DisplayName("스파이: 스파이는 제시어 + 스파이 안내, 라이어는 카테고리만")
    void spyCards() {
        LiarCard spy = LiarMode.SPY.cardFor(LiarRole.SPY, "음식", "김치찌개", null);
        LiarCard liar = LiarMode.SPY.cardFor(LiarRole.LIAR, "음식", "김치찌개", null);

        assertThat(spy.word()).isEqualTo("김치찌개");
        assertThat(spy.notice()).contains("스파이");
        assertThat(liar.word()).isNull();
    }

    @Test
    @DisplayName("판정: 동률·시민 지목 -> 라이어 편 승리, 라이어 지목 -> 추측 기회, 스파이 지목 -> 한 바퀴 더")
    void judge() {
        for (LiarMode mode : LiarMode.values()) {
            assertThat(mode.judge(null)).isEqualTo(LiarVoteOutcome.LIAR_TEAM_WINS);
            assertThat(mode.judge(LiarRole.CITIZEN)).isEqualTo(LiarVoteOutcome.LIAR_TEAM_WINS);
            assertThat(mode.judge(LiarRole.LIAR)).isEqualTo(LiarVoteOutcome.LIAR_GUESS);
        }
        assertThat(LiarMode.SPY.judge(LiarRole.SPY)).isEqualTo(LiarVoteOutcome.SPY_ELIMINATED);
    }
}
