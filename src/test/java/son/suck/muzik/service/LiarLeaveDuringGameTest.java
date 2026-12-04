package son.suck.muzik.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import son.suck.muzik.domain.*;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 게임 도중 나가기 (마피아에서 겪은 "나간 사람 때문에 게임이 멈춤" 문제를 라이어에서는 처음부터 막는다).
 * 퇴장은 실제 경로 그대로: LiarRoomService.leaveRoom -> 공통 RoomService(탈주 표시) -> 이벤트 -> LiarRoomEventListener -> 엔진
 */
class LiarLeaveDuringGameTest extends LiarGameTestSupport {

    private void leave(Long participantId) {
        liarRoomService.leaveRoom(roomId, userOf(participantId));
        nextRequest();
    }

    @Test
    @DisplayName("설명 차례인 사람이 나가면 10초를 기다리지 않고 바로 다음 사람 차례")
    void speakerLeavesNextTurnImmediately() {
        startGame(LiarMode.NORMAL, 4);
        runLatestScheduled();   // 첫 차례
        List<Long> order = state().getSpeakOrder();
        Long speaker = order.get(0);
        if (state().roleOf(speaker) == LiarRole.LIAR) {   // 라이어가 나가면 게임이 끝나므로 시민 차례에서 확인
            runLatestScheduled();
            speaker = order.get(1);
        }
        int index = order.indexOf(speaker);

        leave(speaker);

        assertThat(state().getPhase()).isEqualTo(LiarPhase.EXPLAIN);
        assertThat(state().currentSpeaker()).isEqualTo(order.get(index + 1));
        assertThat(chats()).anyMatch(m -> m.message().contains("나갔어요"));
        assertThat(em.find(GameParticipant.class, speaker).isLeftGame()).as("게임 중에는 행을 지우지 않고 탈주 표시").isTrue();
    }

    @Test
    @DisplayName("라이어가 나가면 즉시 시민 승리, 방은 대기 상태가 되고 탈주자 행은 정리된다")
    void liarLeavesCitizensWin() {
        startGame(LiarMode.NORMAL, 4);
        runLatestScheduled();
        Long liar = participantWithRole(LiarRole.LIAR);

        leave(liar);

        assertThat(gameEnds()).singleElement().satisfies(end -> assertThat(end.winner()).isEqualTo("CITIZEN"));
        assertThat(roomStatus()).isEqualTo(RoomStatus.WAITING);
        assertThat(em.find(GameParticipant.class, liar)).as("탈주자 행 삭제").isNull();
        assertThat(em.find(GameRoom.class, roomId).getParticipants()).hasSize(3);
    }

    @Test
    @DisplayName("남은 사람이 3명 미만이 되면 라이어 편 승리 (3명 게임에서 시민 1명 이탈)")
    void tooFewPlayersLiarWins() {
        startGame(LiarMode.NORMAL, 3);
        runLatestScheduled();

        leave(participantsWithRole(LiarRole.CITIZEN).get(0));

        assertThat(gameEnds()).singleElement().satisfies(end -> assertThat(end.winner()).isEqualTo("LIAR"));
        assertThat(roomStatus()).as("END 에 머물지 않으므로 남은 2명이 사람을 더 모아 다시 시작할 수 있다")
                .isEqualTo(RoomStatus.WAITING);
    }

    @Test
    @DisplayName("투표 중 아직 투표하지 않은 사람이 나가 남은 전원이 투표한 상태가 되면 바로 마감")
    void voteClosesWhenLastNonVoterLeaves() {
        startGame(LiarMode.NORMAL, 5);
        skipToVote();
        Long liar = participantWithRole(LiarRole.LIAR);
        List<Long> citizens = participantsWithRole(LiarRole.CITIZEN);
        Long leaver = citizens.get(3);
        for (Long voter : state().activeParticipants()) {
            if (!voter.equals(leaver)) {
                liarGameService.vote(roomId, userOf(voter), voter.equals(liar) ? citizens.get(0) : liar);
            }
        }
        nextRequest();
        assertThat(state().getPhase()).isEqualTo(LiarPhase.VOTE);

        leave(leaver);

        assertThat(state().getPhase()).isEqualTo(LiarPhase.GUESS);
    }

    @Test
    @DisplayName("[스파이] 스파이가 나가면 그 사람만 빠지고 게임은 그대로 계속된다")
    void spyLeavesGameContinues() {
        startGame(LiarMode.SPY, 6);
        runLatestScheduled();
        Long spy = participantWithRole(LiarRole.SPY);
        if (spy.equals(state().currentSpeaker())) {
            runLatestScheduled();
        }
        LiarPhase before = state().getPhase();

        leave(spy);

        assertThat(gameEnds()).isEmpty();
        assertThat(state().getPhase()).isEqualTo(before);
        assertThat(state().getRound()).isEqualTo(1);
        assertThat(state().activeParticipants()).hasSize(5).doesNotContain(spy);
    }

    @Test
    @DisplayName("게임 도중 전원이 나가면 방과 라이어 설정이 삭제된다")
    void everyoneLeavesRoomDeleted() {
        startGame(LiarMode.NORMAL, 3);
        runLatestScheduled();
        Long liarUser = userOf(participantWithRole(LiarRole.LIAR));
        List<Long> citizenUsers = participantsWithRole(LiarRole.CITIZEN).stream().map(this::userOf).toList();

        // 시민 1명 이탈 -> 인원 부족으로 게임 종료(상태 삭제) -> 나머지는 대기 중 일반 퇴장
        for (Long user : citizenUsers) {
            liarRoomService.leaveRoom(roomId, user);
            nextRequest();
        }
        liarRoomService.leaveRoom(roomId, liarUser);
        nextRequest();

        assertThat(em.find(GameRoom.class, roomId)).isNull();
        assertThat(em.find(LiarRoomConfig.class, roomId)).isNull();
    }
}
