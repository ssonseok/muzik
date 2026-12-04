package son.suck.muzik.session;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import son.suck.muzik.domain.LiarMode;
import son.suck.muzik.domain.LiarPhase;
import son.suck.muzik.domain.LiarRole;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 라이어 게임 진행 상태: 설명 순서·차례·채팅 허용·투표 집계 (DB 없이) */
class LiarGameStateTest {

    // 참가자ID 1(라이어) 2 3 4 (시민)
    private LiarGameState state;

    @BeforeEach
    void setUp() {
        Map<Long, LiarRole> roles = new LinkedHashMap<>();
        roles.put(1L, LiarRole.LIAR);
        roles.put(2L, LiarRole.CITIZEN);
        roles.put(3L, LiarRole.CITIZEN);
        roles.put(4L, LiarRole.CITIZEN);
        state = new LiarGameState(10L, LiarMode.NORMAL, "음식", "김치찌개", null, roles);
        for (long id = 1; id <= 4; id++) {
            state.addPlayer(id, id * 100, "p" + id);
        }
    }

    @Test
    @DisplayName("설명 순서는 남은 사람 전원의 무작위 순열이고, 시드가 다르면 다른 순서도 나온다")
    void speakOrderIsShuffledPermutation() {
        Set<List<Long>> seen = new HashSet<>();
        for (int seed = 0; seed < 30; seed++) {
            state.startExplainRound(new Random(seed));
            assertThat(state.getSpeakOrder()).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
            seen.add(state.getSpeakOrder());
        }
        assertThat(seen).as("항상 같은 순서면 먼저 말하는 사람이 고정된다").hasSizeGreaterThan(1);
    }

    @Test
    @DisplayName("차례를 넘기면 다음 사람, 나간 사람은 건너뛰고, 끝까지 가면 false")
    void advanceTurnSkipsLeftPlayers() {
        state.startExplainRound(new Random(1));
        state.enter(LiarPhase.EXPLAIN, 0);
        List<Long> order = state.getSpeakOrder();
        state.markLeft(order.get(1));

        assertThat(state.advanceTurn()).isTrue();
        assertThat(state.currentSpeaker()).isEqualTo(order.get(0));
        assertThat(state.advanceTurn()).isTrue();
        assertThat(state.currentSpeaker()).as("두 번째 사람은 나가서 건너뜀").isEqualTo(order.get(2));
        assertThat(state.advanceTurn()).isTrue();
        assertThat(state.advanceTurn()).isFalse();
    }

    @Test
    @DisplayName("설명 중에는 차례인 사람만, 토론·투표 중에는 모두, 카드 확인·추측 중에는 아무도 채팅 불가")
    void chatPermission() {
        state.startExplainRound(new Random(2));
        state.enter(LiarPhase.EXPLAIN, 0);
        state.advanceTurn();
        Long speaker = state.currentSpeaker();
        Long other = state.getSpeakOrder().get(1);

        assertThat(state.canChat(speaker)).isTrue();
        assertThat(state.canChat(other)).isFalse();

        state.enter(LiarPhase.DISCUSS, 0);
        assertThat(state.canChat(other)).isTrue();
        state.markLeft(other);
        assertThat(state.canChat(other)).as("나간 사람").isFalse();

        state.enter(LiarPhase.GUESS, 0);
        assertThat(state.canChat(speaker)).isFalse();
    }

    @Test
    @DisplayName("투표: 최다 득표 1명이면 그 사람, 동률이면 null, 다시 투표하면 바뀐 표로 센다")
    void tally() {
        state.enter(LiarPhase.VOTE, 0);
        state.vote(2L, 1L);
        state.vote(3L, 1L);
        state.vote(4L, 2L);
        state.vote(1L, 2L);
        assertThat(state.tally()).as("2:2 동률").isNull();

        state.vote(4L, 1L);   // 마음을 바꿈
        assertThat(state.tally()).isEqualTo(1L);
        assertThat(state.allVoted()).isTrue();
    }

    @Test
    @DisplayName("나간 사람의 표와 나간 사람에게 간 표는 세지 않는다")
    void tallyIgnoresLeftPlayers() {
        state.enter(LiarPhase.VOTE, 0);
        state.vote(2L, 3L);
        state.vote(4L, 3L);
        state.vote(1L, 2L);
        state.markLeft(3L);

        assertThat(state.tally()).isEqualTo(2L);
    }

    @Test
    @DisplayName("투표 규칙: 투표 시간에만, 자기 자신·나간 사람은 지목 불가")
    void voteValidation() {
        assertThatThrownBy(() -> state.vote(2L, 1L)).isInstanceOf(IllegalStateException.class);

        state.enter(LiarPhase.VOTE, 0);
        state.markLeft(4L);
        assertThatThrownBy(() -> state.vote(2L, 2L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> state.vote(2L, 4L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> state.vote(4L, 1L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("제시어 추측은 띄어쓰기·특수문자를 무시하고, 빈 값은 오답")
    void guess() {
        assertThat(state.isCorrectGuess(" 김치 찌개!")).isTrue();
        assertThat(state.isCorrectGuess("된장찌개")).isFalse();
        assertThat(state.isCorrectGuess("  ")).isFalse();
    }
}
