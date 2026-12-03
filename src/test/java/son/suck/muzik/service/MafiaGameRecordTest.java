package son.suck.muzik.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.MafiaNightActionRequestDto;
import son.suck.muzik.repository.GameRecordPlayerRepository;
import son.suck.muzik.repository.GameRecordRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 마피아 게임이 끝나면 결과가 기록되는지 (공통 판·참가자 승패 + 마피아 상세)
 * 4인 게임(마피아1 경찰1 시민2), 첫 밤에서 출발 - 준비 과정은 MafiaGameTestSupport
 */
class MafiaGameRecordTest extends MafiaGameTestSupport {

    @Autowired
    GameRecordRepository recordRepository;
    @Autowired
    GameRecordPlayerRepository recordPlayerRepository;

    @Test
    @DisplayName("시민 2명 탈주로 마피아 승: 마피아 WIN, 경찰 LOSE, 탈주자 LOSE(사인 LEFT) + 판 상세")
    void mafiaWinsByCitizensLeaving() {
        List<GameParticipant> citizens = participants().stream()
                .filter(p -> p.getMafiaRole() == Mafia_Role.CITIZEN).toList();
        Long mafiaUser = withRole(Mafia_Role.MAFIA).getUser().getId();
        Long policeUser = withRole(Mafia_Role.POLICE).getUser().getId();

        leave(citizens.get(0));
        leave(citizens.get(1));   // 마피아1 : 시민팀1 -> 즉시 종료

        GameRecord record = onlyRecord();
        assertThat(record.getGameType()).isEqualTo(RoomType.mafia);
        assertThat(record.getPlayerCount()).isEqualTo(4);

        assertThat(resultOf(record, mafiaUser).getResult()).isEqualTo(GameResult.WIN);
        assertThat(resultOf(record, policeUser).getResult()).isEqualTo(GameResult.LOSE);
        for (GameParticipant citizen : citizens) {
            GameRecordPlayer row = resultOf(record, citizen.getUser().getId());
            MafiaPlayerResult detail = em.find(MafiaPlayerResult.class, row.getId());
            assertThat(row.getResult()).isEqualTo(GameResult.LOSE);
            assertThat(detail.isLeftGame()).isTrue();
            assertThat(detail.getDeathCause()).isEqualTo(MafiaDeathCause.LEFT);
            assertThat(detail.getRole()).isEqualTo(Mafia_Role.CITIZEN);
            assertThat(detail.getTeam()).isEqualTo(MafiaTeam.CITIZEN);
        }

        MafiaRecordDetail detail = em.find(MafiaRecordDetail.class, record.getId());
        assertThat(detail.getWinnerTeam()).isEqualTo(MafiaTeam.MAFIA);
        assertThat(detail.getMafiaCount()).isEqualTo(1);
        assertThat(detail.getNightsPlayed()).isZero();
    }

    @Test
    @DisplayName("탈주자는 자기 팀이 이겨도 LOSE (먼저 나간 시민은 시민팀 승리에도 패배)")
    void leaverLosesEvenIfTeamWins() {
        GameParticipant earlyLeaver = participants().stream()
                .filter(p -> p.getMafiaRole() == Mafia_Role.CITIZEN).findFirst().orElseThrow();
        Long policeUser = withRole(Mafia_Role.POLICE).getUser().getId();

        leave(earlyLeaver);                         // 마피아1 : 시민팀2 -> 계속
        leave(withRole(Mafia_Role.MAFIA));          // 마피아 0 -> 시민팀 승리

        GameRecord record = onlyRecord();
        assertThat(em.find(MafiaRecordDetail.class, record.getId()).getWinnerTeam()).isEqualTo(MafiaTeam.CITIZEN);
        assertThat(resultOf(record, policeUser).getResult()).isEqualTo(GameResult.WIN);
        assertThat(resultOf(record, earlyLeaver.getUser().getId()).getResult())
                .as("시민팀이 이겼지만 탈주했으므로 패배").isEqualTo(GameResult.LOSE);
    }

    @Test
    @DisplayName("밤에 살해된 사람: 사인 NIGHT_KILL, 생존 false, 그래도 팀이 이기면 WIN + 진행된 밤 수 기록")
    void nightKillRecorded() {
        GameParticipant mafia = withRole(Mafia_Role.MAFIA);
        GameParticipant victim = participants().stream()
                .filter(p -> p.getMafiaRole() == Mafia_Role.CITIZEN).findFirst().orElseThrow();

        mafiaPlayService.processNightAction(mafia.getUser().getId(),
                nightAction(victim.getId(), MafiaNightActionRequestDto.ActionType.MAFIA_KILL));
        runLatestScheduled();          // 첫 밤 정산 -> victim 사망
        nextRequest();

        leave(mafia);                  // 마피아 탈주 -> 시민팀 승리로 종료

        GameRecord record = onlyRecord();
        GameRecordPlayer victimRow = resultOf(record, victim.getUser().getId());
        MafiaPlayerResult victimDetail = em.find(MafiaPlayerResult.class, victimRow.getId());
        assertThat(victimDetail.getDeathCause()).isEqualTo(MafiaDeathCause.NIGHT_KILL);
        assertThat(victimDetail.isSurvived()).isFalse();
        assertThat(victimRow.getResult()).as("죽었어도 시민팀이 이겼으므로 승리").isEqualTo(GameResult.WIN);
        assertThat(em.find(MafiaRecordDetail.class, record.getId()).getNightsPlayed()).isEqualTo(1);
    }

    @Test
    @DisplayName("이미 끝난 판에 승패 판정이 다시 불려도 기록은 한 번만 (중복 저장 방지)")
    void recordedOnce() {
        leave(withRole(Mafia_Role.MAFIA));   // 시민팀 승리로 종료

        mafiaPlayService.checkGameEndCondition(roomId);   // 늦게 도착한 정산 등으로 다시 호출되는 경우
        nextRequest();

        assertThat(recordRepository.findAll()).filteredOn(r -> roomId.equals(r.getRoomId())).hasSize(1);
    }

    @Test
    @DisplayName("게임이 끝나지 않으면 기록하지 않음")
    void notRecordedWhileInProgress() {
        leave(participants().stream().filter(p -> p.getMafiaRole() == Mafia_Role.CITIZEN).findFirst().orElseThrow());

        assertThat(recordRepository.findAll()).filteredOn(r -> roomId.equals(r.getRoomId())).isEmpty();
    }

    // ===== helpers =====

    private GameRecord onlyRecord() {
        List<GameRecord> records = recordRepository.findAll().stream()
                .filter(r -> roomId.equals(r.getRoomId())).toList();
        assertThat(records).hasSize(1);
        return records.get(0);
    }

    private GameRecordPlayer resultOf(GameRecord record, Long userId) {
        return recordPlayerRepository.findByRecordId(record.getId()).stream()
                .filter(p -> p.getUser().getId().equals(userId))
                .findFirst().orElseThrow();
    }
}
