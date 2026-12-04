package son.suck.muzik.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import son.suck.muzik.domain.LiarMode;
import son.suck.muzik.domain.LiarPhase;
import son.suck.muzik.domain.LiarRole;
import son.suck.muzik.dto.LiarGameView;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 내 시점의 현재 상태 (입장·새로고침 복원용): 내 카드만, 남은 시간 계산값, 추측 가능 여부 */
class LiarGameViewTest extends LiarGameTestSupport {

    @Test
    @DisplayName("진행 중: 단계·종료 시각·설명 순서·내 카드만 돌려준다 (새로고침해도 카드와 카운트다운 복원)")
    void viewDuringGame() {
        startGame(LiarMode.NORMAL, 3);
        runLatestScheduled();
        Long liar = participantWithRole(LiarRole.LIAR);
        Long citizen = participantsWithRole(LiarRole.CITIZEN).get(0);

        LiarGameView liarView = liarGameService.view(roomId, userOf(liar));
        LiarGameView citizenView = liarGameService.view(roomId, userOf(citizen));

        assertThat(liarView.playing()).isTrue();
        assertThat(liarView.phase()).isEqualTo(LiarPhase.EXPLAIN);
        assertThat(liarView.endsAt()).isGreaterThan(0);
        assertThat(liarView.order()).hasSize(3);
        assertThat(liarView.myCard().word()).isNull();
        assertThat(citizenView.myCard().word()).isEqualTo(state().getWord());
        assertThat(citizenView.myParticipantId()).isEqualTo(citizen);
    }

    @Test
    @DisplayName("[바보] 바보의 화면 정보에도 바보라는 표시가 없다")
    void foolViewHasNoHint() {
        startGame(LiarMode.FOOL, 3);
        Long fool = participantWithRole(LiarRole.LIAR);

        LiarGameView view = liarGameService.view(roomId, userOf(fool));

        assertThat(view.myCard().notice()).isNull();
        assertThat(view.myCard().word()).isEqualTo(state().getFoolWord());
    }

    @Test
    @DisplayName("추측 단계에서 지목된 라이어만 canGuess, 게임이 끝나면 playing = false")
    void canGuessOnlyAccusedLiar() {
        startGame(LiarMode.NORMAL, 3);
        skipToVote();
        Long liar = participantWithRole(LiarRole.LIAR);
        everyoneVotes(liar);

        assertThat(liarGameService.view(roomId, userOf(liar)).canGuess()).isTrue();
        assertThat(liarGameService.view(roomId, userOf(participantsWithRole(LiarRole.CITIZEN).get(0))).canGuess()).isFalse();

        runLatestScheduled();   // 추측 시간 초과 -> 종료
        assertThat(liarGameService.view(roomId, users.get("p0")).playing()).isFalse();
    }

    @Test
    @DisplayName("이 게임의 참가자가 아니면 조회할 수 없다")
    void outsiderCannotView() {
        startGame(LiarMode.NORMAL, 3);
        Long outsider = newUser("outsider");

        assertThatThrownBy(() -> liarGameService.view(roomId, outsider)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("대기 중 채팅은 방 참가자만 가능")
    void waitingChatOnlyParticipants() {
        startGame(LiarMode.NORMAL, 3);
        everyoneVotesAfterSkip();
        Long outsider = newUser("outsider2");

        liarGameService.sendChat(roomId, users.get("p1"), "다음 판 가자");
        assertThat(chats()).anyMatch(m -> "CHAT".equals(m.type()) && "다음 판 가자".equals(m.message()));
        assertThatThrownBy(() -> liarGameService.sendChat(roomId, outsider, "몰래"))
                .isInstanceOf(IllegalStateException.class);
    }

    private void everyoneVotesAfterSkip() {
        skipToVote();
        everyoneVotes(participantsWithRole(LiarRole.CITIZEN).get(0));   // 라이어 승리로 종료 -> 대기 상태
    }
}
