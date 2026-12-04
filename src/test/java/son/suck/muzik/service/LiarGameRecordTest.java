package son.suck.muzik.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import son.suck.muzik.domain.*;
import son.suck.muzik.repository.GameRecordPlayerRepository;
import son.suck.muzik.repository.LiarRoleStatsRepository;
import son.suck.muzik.repository.UserGameStatsRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 라이어 게임이 끝나면 결과가 기록되는지 (공통 판·참가자 승패 + 라이어 상세 + 누적 통계) */
class LiarGameRecordTest extends LiarGameTestSupport {

    @Autowired
    GameRecordPlayerRepository recordPlayerRepository;
    @Autowired
    UserGameStatsRepository userGameStatsRepository;
    @Autowired
    LiarRoleStatsRepository roleStatsRepository;

    @Test
    @DisplayName("[일반] 라이어가 제시어를 맞혀 승리: 라이어 WIN, 시민 LOSE + 판 상세(모드·제시어·종료 원인)")
    void liarGuessedRight() {
        startGame(LiarMode.NORMAL, 4);
        skipToVote();
        Long liar = participantWithRole(LiarRole.LIAR);
        Long liarUser = userOf(liar);
        String word = state().getWord();
        everyoneVotes(liar);
        liarGameService.guess(roomId, liarUser, word);
        nextRequest();

        GameRecord record = onlyRecord();
        assertThat(record.getGameType()).isEqualTo(RoomType.liar);
        assertThat(record.getPlayerCount()).isEqualTo(4);

        LiarRecordDetail detail = em.find(LiarRecordDetail.class, record.getId());
        assertThat(detail.getMode()).isEqualTo(LiarMode.NORMAL);
        assertThat(detail.getWord()).isEqualTo(word);
        assertThat(detail.getWinnerTeam()).isEqualTo(LiarTeam.LIAR);
        assertThat(detail.getEndReason()).isEqualTo(LiarEndReason.LIAR_GUESSED);
        assertThat(detail.getRounds()).isEqualTo(1);

        List<GameRecordPlayer> rows = recordPlayerRepository.findByRecordId(record.getId());
        assertThat(rows).filteredOn(r -> r.getResult() == GameResult.WIN).singleElement()
                .satisfies(r -> assertThat(r.getUser().getId()).isEqualTo(liarUser));
        assertThat(em.find(LiarPlayerResult.class, winnerRow(rows).getId()).getRole()).isEqualTo(LiarRole.LIAR);
    }

    @Test
    @DisplayName("[스파이] 스파이가 제거된 뒤 라이어 편이 이기면 제거된 스파이도 WIN (팀 결과), 라운드 2")
    void eliminatedSpyWinsWithTeam() {
        startGame(LiarMode.SPY, 5);
        skipToVote();
        Long spy = participantWithRole(LiarRole.SPY);
        Long spyUser = userOf(spy);
        everyoneVotes(spy);
        runLatestScheduled();
        skipToVote();
        everyoneVotes(participantsWithRole(LiarRole.CITIZEN).get(0));   // 시민 지목 -> 라이어 편 승리

        GameRecord record = onlyRecord();
        GameRecordPlayer spyRow = rowOf(record, spyUser);
        LiarPlayerResult spyDetail = em.find(LiarPlayerResult.class, spyRow.getId());
        assertThat(spyRow.getResult()).isEqualTo(GameResult.WIN);
        assertThat(spyDetail.isEliminated()).isTrue();
        assertThat(spyDetail.getTeam()).isEqualTo(LiarTeam.LIAR);

        LiarRecordDetail detail = em.find(LiarRecordDetail.class, record.getId());
        assertThat(detail.getRounds()).isEqualTo(2);
        assertThat(detail.getEndReason()).isEqualTo(LiarEndReason.CITIZEN_ACCUSED);
    }

    @Test
    @DisplayName("탈주자는 자기 편이 이겨도 LOSE, 탈주 기록은 게임이 끝나 행이 지워진 뒤에도 남는다")
    void leaverLosesEvenIfTeamWins() {
        startGame(LiarMode.NORMAL, 5);
        runLatestScheduled();
        Long leaver = participantsWithRole(LiarRole.CITIZEN).get(0);
        Long leaverUser = userOf(leaver);
        if (leaver.equals(state().currentSpeaker())) {
            runLatestScheduled();
        }
        liarRoomService.leaveRoom(roomId, leaverUser);
        nextRequest();

        skipToVote();
        Long liar = participantWithRole(LiarRole.LIAR);
        everyoneVotes(liar);
        liarGameService.guess(roomId, userOf(liar), "떡볶이");   // 틀림 -> 시민 승리
        nextRequest();

        GameRecordPlayer leaverRow = rowOf(onlyRecord(), leaverUser);
        assertThat(leaverRow.getResult()).isEqualTo(GameResult.LOSE);
        assertThat(em.find(LiarPlayerResult.class, leaverRow.getId()).isLeftGame()).isTrue();
        assertThat(em.find(GameParticipant.class, leaver)).as("탈주자 참가 행은 정리").isNull();
        assertThat(userGameStatsRepository.findByUserIdAndGameType(leaverUser, RoomType.liar).orElseThrow().getLeaves())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("누적 통계: 두 판 뒤 user_game_stats(라이어)·liar_role_stats 가 원본 기록 GROUP BY 결과와 같다")
    void statsMatchRawRecords() {
        startGame(LiarMode.NORMAL, 3);
        skipToVote();
        everyoneVotes(participantsWithRole(LiarRole.CITIZEN).get(0));   // 1판: 라이어 승리

        liarGameService.start(roomId, users.get("p0"));                 // 같은 방에서 2판
        nextRequest();
        skipToVote();
        Long liar = participantWithRole(LiarRole.LIAR);
        everyoneVotes(liar);
        liarGameService.guess(roomId, userOf(liar), "떡볶이");         // 2판: 시민 승리
        nextRequest();

        List<Object[]> raw = em.createQuery("""
                select rp.user.id, d.mode, r.role, count(r), sum(case when rp.result = :win then 1 else 0 end)
                from LiarPlayerResult r join r.recordPlayer rp
                join LiarRecordDetail d on d.id = rp.record.id
                group by rp.user.id, d.mode, r.role
                """, Object[].class).setParameter("win", GameResult.WIN).getResultList();
        assertThat(raw).isNotEmpty();
        for (Object[] row : raw) {
            LiarRoleStats stats = roleStatsRepository.findByUserId((Long) row[0]).stream()
                    .filter(s -> s.getMode() == row[1] && s.getRole() == row[2]).findFirst().orElseThrow();
            assertThat(stats.getPlays()).isEqualTo(((Number) row[3]).intValue());
            assertThat(stats.getWins()).isEqualTo(((Number) row[4]).intValue());
        }

        for (Long userId : users.values()) {
            UserGameStats games = userGameStatsRepository.findByUserIdAndGameType(userId, RoomType.liar).orElseThrow();
            long wins = em.createQuery("""
                    select count(rp) from GameRecordPlayer rp
                    where rp.user.id = :u and rp.record.gameType = :t and rp.result = :win
                    """, Long.class)
                    .setParameter("u", userId).setParameter("t", RoomType.liar).setParameter("win", GameResult.WIN)
                    .getSingleResult();
            assertThat(games.getPlays()).isEqualTo(2);
            assertThat(games.getWins()).isEqualTo((int) wins);
        }
    }

    private GameRecord onlyRecord() {
        return em.createQuery("select r from GameRecord r", GameRecord.class).getSingleResult();
    }

    private GameRecordPlayer rowOf(GameRecord record, Long userId) {
        return recordPlayerRepository.findByRecordId(record.getId()).stream()
                .filter(r -> r.getUser().getId().equals(userId)).findFirst().orElseThrow();
    }

    private GameRecordPlayer winnerRow(List<GameRecordPlayer> rows) {
        return rows.stream().filter(r -> r.getResult() == GameResult.WIN).findFirst().orElseThrow();
    }
}
