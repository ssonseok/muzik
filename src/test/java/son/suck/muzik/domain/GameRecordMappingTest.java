package son.suck.muzik.domain;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import son.suck.muzik.repository.GameRecordPlayerRepository;
import son.suck.muzik.repository.GameRecordRepository;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 게임 기록 테이블 매핑: 공통(판·참가자) + 마피아 상세 1:1, (판, 유저) 중복 방지 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:record;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class GameRecordMappingTest {

    @Autowired
    EntityManager em;
    @Autowired
    GameRecordRepository recordRepository;
    @Autowired
    GameRecordPlayerRepository playerRepository;

    @Test
    @DisplayName("판 1개 + 참가자별 승패 + 마피아 상세(1:1, 같은 PK) 저장·조회")
    void saveAndLoad() {
        Users police = user("police");
        Users mafia = user("mafia");

        GameRecord record = GameRecord.builder()
                .gameType(RoomType.mafia).roomId(7L).playerCount(2).endedAt(LocalDateTime.now()).build();
        GameRecordPlayer policeRow = record.addPlayer(police, GameResult.WIN);
        GameRecordPlayer mafiaRow = record.addPlayer(mafia, GameResult.LOSE);
        recordRepository.save(record);

        em.persist(MafiaRecordDetail.builder().record(record).winnerTeam(MafiaTeam.CITIZEN).nightsPlayed(2).mafiaCount(1).build());
        em.persist(MafiaPlayerResult.builder().recordPlayer(policeRow).role(Mafia_Role.POLICE).survived(true).build());
        em.persist(MafiaPlayerResult.builder().recordPlayer(mafiaRow).role(Mafia_Role.MAFIA).survived(false)
                .deathCause(MafiaDeathCause.EXECUTION).build());
        em.flush();
        em.clear();

        assertThat(playerRepository.findByRecordId(record.getId()))
                .extracting(p -> p.getUser().getNickname(), GameRecordPlayer::getResult)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("police", GameResult.WIN),
                        org.assertj.core.groups.Tuple.tuple("mafia", GameResult.LOSE));

        MafiaPlayerResult loaded = em.find(MafiaPlayerResult.class, mafiaRow.getId());
        assertThat(loaded.getTeam()).as("팀은 직업에서 결정").isEqualTo(MafiaTeam.MAFIA);
        assertThat(loaded.getDeathCause()).isEqualTo(MafiaDeathCause.EXECUTION);
        assertThat(em.find(MafiaRecordDetail.class, record.getId()).getWinnerTeam()).isEqualTo(MafiaTeam.CITIZEN);
    }

    @Test
    @DisplayName("노래 퀴즈도 같은 공통 테이블 + 노래 퀴즈 상세(판: 장르·출제 곡 수 / 참가자: 점수·맞힌 곡·순위)")
    void muzikSaveAndLoad() {
        Users winner = user("winner");
        GameRecord record = GameRecord.builder()
                .gameType(RoomType.muzik).roomId(3L).playerCount(1).endedAt(LocalDateTime.now()).build();
        GameRecordPlayer row = record.addPlayer(winner, GameResult.WIN);
        recordRepository.save(record);

        em.persist(MuzikRecordDetail.builder().record(record).genre("발라드").musicCount(10).startYear(2000).endYear(2010).build());
        em.persist(MuzikPlayerResult.builder().recordPlayer(row).score(70).correctCount(7).ranking(1).build());
        em.flush();
        em.clear();

        MuzikRecordDetail detail = em.find(MuzikRecordDetail.class, record.getId());
        assertThat(detail.getGenre()).isEqualTo("발라드");
        assertThat(detail.getMusicCount()).isEqualTo(10);
        MuzikPlayerResult result = em.find(MuzikPlayerResult.class, row.getId());
        assertThat(result.getCorrectCount()).isEqualTo(7);
        assertThat(result.getRanking()).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 판에 같은 사람을 두 번 기록하면 DB 유니크 제약이 막는다")
    void samePlayerTwiceRejected() {
        Users someone = user("someone");
        GameRecord record = GameRecord.builder()
                .gameType(RoomType.mafia).playerCount(1).endedAt(LocalDateTime.now()).build();
        record.addPlayer(someone, GameResult.WIN);
        record.addPlayer(someone, GameResult.LOSE);

        assertThatThrownBy(() -> {
            recordRepository.save(record);
            em.flush();
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    private Users user(String name) {
        Users user = Users.builder().loginId(name).password("pw").nickname(name).build();
        user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.ONLINE).build());
        em.persist(user);
        return user;
    }
}
