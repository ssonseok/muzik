package son.suck.muzik.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.LiarChatMessage;
import son.suck.muzik.dto.LiarGameEndMessage;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/** 라이어 게임 한 판의 흐름 (시작·카드·설명 차례·투표·추측·스파이 제거·종료) */
class LiarGameFlowTest extends LiarGameTestSupport {

    // ---------------- 시작·카드 ----------------

    @Test
    @DisplayName("[일반] 시작하면 방이 진행 중이 되고, 카드는 개인 큐로만: 라이어 1명은 제시어 없이 안내, 나머지는 같은 제시어")
    void normalStartSendsPrivateCards() {
        startGame(LiarMode.NORMAL, 4);

        assertThat(roomStatus()).isEqualTo(RoomStatus.PLAYING);
        assertThat(state().getPhase()).isEqualTo(LiarPhase.CARD);

        List<LiarCard> cards = users.values().stream().map(this::cardOf).toList();
        assertThat(cards).filteredOn(c -> c.word() == null).singleElement()
                .satisfies(c -> assertThat(c.notice()).contains("라이어"));
        assertThat(cards).filteredOn(c -> c.word() != null).hasSize(3)
                .extracting(LiarCard::word).containsOnly(state().getWord());
    }

    @Test
    @DisplayName("[바보] 모든 카드가 같은 모양(안내 없음)이고 한 명만 다른 제시어 -> 바보는 자기가 바보인 줄 모른다")
    void foolCardsLookTheSame() {
        startGame(LiarMode.FOOL, 3);

        List<LiarCard> cards = users.values().stream().map(this::cardOf).toList();
        assertThat(cards).allMatch(c -> c.notice() == null && c.word() != null);
        assertThat(cards).filteredOn(c -> c.word().equals(state().getFoolWord())).hasSize(1);
        assertThat(state().getFoolWord()).isNotEqualTo(state().getWord());
    }

    @Test
    @DisplayName("방장만, 대기 중에만, 모드 최소 인원 이상일 때만 시작 (스파이 4명 불가)")
    void startRules() {
        startGame(LiarMode.NORMAL, 3);
        assertThatThrownBy(() -> liarGameService.start(roomId, users.get("p0")))
                .isInstanceOf(IllegalStateException.class);

        users.clear();
        for (int i = 0; i < 4; i++) {
            users.put("s" + i, newUser("s" + i));
        }
        var request = new son.suck.muzik.dto.LiarCreateRoomRequest();
        request.setRoomName("spy");
        request.setMaxPlayers(6);
        request.setMode(LiarMode.SPY);
        Long spyRoom = liarRoomService.createRoom(request, users.get("s0")).getRoomId();
        users.values().stream().skip(1).forEach(id -> liarRoomService.joinRoom(spyRoom, id));
        nextRequest();

        assertThatThrownBy(() -> liarGameService.start(spyRoom, users.get("s1")))
                .as("방장이 아님").hasMessageContaining("방장");
        assertThatThrownBy(() -> liarGameService.start(spyRoom, users.get("s0")))
                .hasMessageContaining("5명");
    }

    @Test
    @DisplayName("[카테고리] 방장이 정한 카테고리로만 진행된다 (바보 모드도 그 안에서 두 단어)")
    void fixedCategoryIsUsed() {
        startGame(LiarMode.FOOL, 3, "동물");

        assertThat(state().getCategory()).isEqualTo("동물");
        assertThat(List.of(state().getWord(), state().getFoolWord())).containsExactlyInAnyOrder("강아지", "고양이");
        assertThat(users.values().stream().map(this::cardOf).map(LiarCard::category)).containsOnly("동물");
    }

    @Test
    @DisplayName("[카테고리] 정하지 않으면 카테고리는 매 판 무작위로 뽑힌다")
    void randomCategoryWhenNotFixed() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        startGame(LiarMode.NORMAL, 3);
        for (int game = 0; game < 12; game++) {
            seen.add(state().getCategory());
            skipToVote();
            everyoneVotes(participantsWithRole(LiarRole.CITIZEN).get(0));   // 라이어 승리로 종료 -> 대기
            liarGameService.start(roomId, users.get("p0"));
            nextRequest();
        }

        assertThat(seen).as("12판 동안 두 카테고리가 모두 나온다 (시드 고정)").containsExactlyInAnyOrder("음식", "동물");
    }

    // ---------------- 설명 차례·채팅 ----------------

    @Test
    @DisplayName("[설명] 차례인 사람만 여러 번 말할 수 있고, 다른 사람 채팅은 방송되지 않으며, 말 안 하면 '(말하지 않음)'")
    void explainTurns() {
        startGame(LiarMode.NORMAL, 3);
        runLatestScheduled();   // 카드 확인 끝 -> 첫 차례

        List<Long> order = state().getSpeakOrder();
        assertThat(state().getPhase()).isEqualTo(LiarPhase.EXPLAIN);
        assertThat(state().currentSpeaker()).isEqualTo(order.get(0));

        Long first = userOf(order.get(0));
        Long second = userOf(order.get(1));
        liarGameService.sendChat(roomId, first, "이건");
        liarGameService.sendChat(roomId, first, "음식이고");
        liarGameService.sendChat(roomId, second, "끼어들기");

        assertThat(chats()).filteredOn(m -> "SPEECH".equals(m.type()))
                .extracting(LiarChatMessage::message).containsExactly("이건", "음식이고");
        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(second)), eq("/queue/liar-notice"), any());

        runLatestScheduled();   // 첫 사람 10초 끝
        assertThat(state().currentSpeaker()).isEqualTo(order.get(1));
        runLatestScheduled();   // 두 번째 사람은 말 안 함
        assertThat(chats()).filteredOn(m -> "(말하지 않음)".equals(m.message()))
                .singleElement().satisfies(m -> assertThat(m.participantId()).isEqualTo(order.get(1)));

        runLatestScheduled();   // 마지막 사람 끝 -> 토론
        assertThat(state().getPhase()).isEqualTo(LiarPhase.DISCUSS);
        liarGameService.sendChat(roomId, second, "누가 라이어야");
        assertThat(chats()).filteredOn(m -> "CHAT".equals(m.type())).hasSize(1);

        runLatestScheduled();   // 토론 끝 -> 투표
        assertThat(state().getPhase()).isEqualTo(LiarPhase.VOTE);
    }

    // ---------------- 투표·추측·종료 ----------------

    @Test
    @DisplayName("[일반] 라이어 지목 -> 추측 기회 -> 맞히면 라이어 승리, 방은 바로 대기 상태(다음 판 가능)")
    void liarGuessesRight() {
        startGame(LiarMode.NORMAL, 4);
        skipToVote();
        Long liar = participantWithRole(LiarRole.LIAR);

        everyoneVotes(liar);   // 전원 투표 -> 즉시 마감
        assertThat(state().getPhase()).isEqualTo(LiarPhase.GUESS);

        liarGameService.guess(roomId, userOf(liar), " " + state().getWord() + "!");   // 띄어쓰기·특수문자는 무시
        nextRequest();

        assertThat(gameEnds()).singleElement().satisfies(end -> {
            assertThat(end.winner()).isEqualTo("LIAR");
            assertThat(end.word()).isNotNull();
        });
        assertThat(roomStatus()).isEqualTo(RoomStatus.WAITING);
        assertThat(liarGameService.gameState(roomId)).isNull();
    }

    @Test
    @DisplayName("[일반] 라이어가 틀리면 시민 승리")
    void liarGuessesWrong() {
        startGame(LiarMode.NORMAL, 3);
        skipToVote();
        Long liar = participantWithRole(LiarRole.LIAR);
        everyoneVotes(liar);

        liarGameService.guess(roomId, userOf(liar), "떡볶이");
        nextRequest();
        assertThat(gameEnds()).singleElement().satisfies(end -> assertThat(end.winner()).isEqualTo("CITIZEN"));
    }

    @Test
    @DisplayName("[일반] 추측 시간 초과 -> 시민 승리")
    void guessTimeout() {
        startGame(LiarMode.NORMAL, 3);
        skipToVote();
        everyoneVotes(participantWithRole(LiarRole.LIAR));

        runLatestScheduled();   // 추측 20초 끝
        assertThat(gameEnds()).singleElement().satisfies(end -> assertThat(end.winner()).isEqualTo("CITIZEN"));
    }

    @Test
    @DisplayName("[바보] 바보를 지목해도 추측 기회가 있고, 바보가 받은 단어는 정답이 아니다")
    void foolGetsGuessChance() {
        startGame(LiarMode.FOOL, 3);
        skipToVote();
        Long fool = participantWithRole(LiarRole.LIAR);
        everyoneVotes(fool);
        assertThat(state().getPhase()).isEqualTo(LiarPhase.GUESS);

        liarGameService.guess(roomId, userOf(fool), state().getFoolWord());
        nextRequest();
        assertThat(gameEnds()).singleElement().satisfies(end -> assertThat(end.winner()).isEqualTo("CITIZEN"));
    }

    @Test
    @DisplayName("시민이 지목되면 바로 라이어 승리, 다른 사람은 추측할 수 없다")
    void citizenAccusedLiarWins() {
        startGame(LiarMode.NORMAL, 4);
        skipToVote();
        Long citizen = participantsWithRole(LiarRole.CITIZEN).get(0);

        everyoneVotes(citizen);

        assertThat(gameEnds()).singleElement().satisfies(end -> assertThat(end.winner()).isEqualTo("LIAR"));
        assertThat(roomStatus()).isEqualTo(RoomStatus.WAITING);
    }

    @Test
    @DisplayName("동률이면 아무도 지목되지 않아 라이어 승리 (마감 시간에 판정)")
    void tieLiarWins() {
        startGame(LiarMode.NORMAL, 4);
        skipToVote();
        List<Long> p = state().activeParticipants();
        liarGameService.vote(roomId, userOf(p.get(0)), p.get(1));
        liarGameService.vote(roomId, userOf(p.get(1)), p.get(0));

        runLatestScheduled();   // 투표 20초 끝

        assertThat(gameEnds()).singleElement().satisfies(end -> {
            assertThat(end.winner()).isEqualTo("LIAR");
            assertThat(end.reason()).contains("아무도");
        });
    }

    @Test
    @DisplayName("[타이머] 전원 투표로 일찍 마감된 뒤 원래 투표 마감 타이머가 늦게 실행돼도 아무 일도 없다 (한 판이 두 번 끝나지 않음)")
    void staleTimerIsIgnored() {
        startGame(LiarMode.NORMAL, 4);
        skipToVote();
        Runnable voteDeadline = scheduled.get(scheduled.size() - 1);
        everyoneVotes(participantsWithRole(LiarRole.CITIZEN).get(0));   // 즉시 종료

        voteDeadline.run();
        nextRequest();

        assertThat(gameEnds()).hasSize(1);
    }

    @Test
    @DisplayName("[타이머] 스파이 조기 마감 후 '한 바퀴 더'를 기다리는 중에 옛 투표 마감 타이머가 실행돼도 다시 판정하지 않는다")
    void staleVoteTimerDuringSpyPause() {
        startGame(LiarMode.SPY, 5);
        skipToVote();
        Runnable voteDeadline = scheduled.get(scheduled.size() - 1);
        everyoneVotes(participantWithRole(LiarRole.SPY));   // 조기 마감 -> 스파이 제거, 3초 뒤 2라운드 예약

        voteDeadline.run();   // 원래 20초 마감이 늦게 실행됨 (버전 검사가 없으면 스파이 표가 무효 -> 동률 -> 라이어 승리로 끝나버림)
        nextRequest();

        assertThat(gameEnds()).isEmpty();
        assertThat(state().getRound()).isEqualTo(2);
    }

    // ---------------- 스파이 ----------------

    @Test
    @DisplayName("[스파이] 스파이 지목 -> 공개·제거 후 한 바퀴 더 (순서 다시 섞고 스파이 제외), 다음 투표에서 시민 지목 -> 라이어 편 승리")
    void spyEliminatedThenAnotherRound() {
        startGame(LiarMode.SPY, 5);
        skipToVote();
        Long spy = participantWithRole(LiarRole.SPY);

        everyoneVotes(spy);

        assertThat(state().getEliminated()).containsExactly(spy);
        assertThat(state().getRound()).isEqualTo(2);
        assertThat(chats()).anyMatch(m -> m.message().contains("스파이였습니다"));

        runLatestScheduled();   // 안내 3초 후 두 번째 설명 시작
        assertThat(state().getPhase()).isEqualTo(LiarPhase.EXPLAIN);
        assertThat(state().getSpeakOrder()).hasSize(4).doesNotContain(spy);

        skipToVote();
        everyoneVotes(participantsWithRole(LiarRole.CITIZEN).get(0));

        LiarGameEndMessage end = gameEnds().get(0);
        assertThat(end.winner()).isEqualTo("LIAR");
        assertThat(end.spyNickname()).isNotNull();
    }

    @Test
    @DisplayName("[스파이] 제거된 스파이는 채팅·투표할 수 없다")
    void eliminatedSpyCannotAct() {
        startGame(LiarMode.SPY, 5);
        skipToVote();
        Long spy = participantWithRole(LiarRole.SPY);
        everyoneVotes(spy);
        runLatestScheduled();
        skipToVote();

        Long target = participantWithRole(LiarRole.LIAR);
        assertThatThrownBy(() -> liarGameService.vote(roomId, userOf(spy), target))
                .isInstanceOf(IllegalStateException.class);
    }
}
