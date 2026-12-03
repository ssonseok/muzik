package son.suck.muzik.service;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.ChatMessageDto;
import son.suck.muzik.repository.GameRecordPlayerRepository;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 노래 퀴즈 게임 종료 시 기록 저장 (실제 JPA + 실제 게임 진행 서비스).
 * 3명(host, guest, guest2)이 발라드 3곡 게임을 한다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:muzikrecord;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({GamePlayServiceImpl.class, MuzikRecordService.class})
class MuzikGameRecordTest {

    @Autowired
    EntityManager em;
    @Autowired
    GamePlayServiceImpl gamePlayService;
    @Autowired
    GameRecordPlayerRepository recordPlayerRepository;

    Long roomId;
    Users host;
    Users guest;
    Users guest2;

    @BeforeEach
    void setUp() {
        for (String title : List.of("하나", "둘", "셋")) {
            em.persist(Music.builder().title(title).artist("가수").genre("발라드").releaseYear(2005).youtubeId(title).build());
        }
        host = newUser("host");
        guest = newUser("guest");
        guest2 = newUser("guest2");

        GameRoom room = GameRoom.builder().roomName("r").maxPlayers(8).genre("발라드")
                .startYear(2000).endYear(2010).musicCount(10).build();   // 10곡 설정이지만 조건에 맞는 곡은 3곡
        em.persist(room);
        for (Users user : List.of(host, guest, guest2)) {
            GameParticipant p = GameParticipant.builder().user(user).gameRoom(room).isHost(user == host).build();
            room.getParticipants().add(p);
            em.persist(p);
        }
        roomId = room.getId();
        nextRequest();

        assertThat(gamePlayService.processStart(message(host, "시작")).getType()).isEqualTo("START");
        nextRequest();
    }

    @Test
    @DisplayName("정답·스킵으로 끝난 판: 점수·맞힌 곡 수·순위(동점 공동 1위)·승패·출제 곡 수가 기록된다")
    void recordsFinishedGame() {
        answerCurrent(guest);        // 1번 곡: guest
        answerCurrent(host);         // 2번 곡: host
        skipCurrent(host, guest);    // 3번(마지막) 곡: 과반 스킵 -> 게임 종료

        assertThat(em.find(GameRoom.class, roomId).getRoomStatus()).isEqualTo(RoomStatus.WAITING);
        assertThat(gamePlayService.activeGameCount()).isZero();

        GameRecord record = singleRecord();
        assertThat(record.getGameType()).isEqualTo(RoomType.muzik);
        assertThat(record.getPlayerCount()).isEqualTo(3);

        MuzikRecordDetail detail = em.find(MuzikRecordDetail.class, record.getId());
        assertThat(detail.getGenre()).isEqualTo("발라드");
        assertThat(detail.getMusicCount()).as("방 설정(10)이 아니라 실제 출제 곡 수").isEqualTo(3);

        Map<String, GameRecordPlayer> rows = rowsByNickname(record);
        assertResult(rows.get("host"), 10, 1, 1, GameResult.WIN);
        assertResult(rows.get("guest"), 10, 1, 1, GameResult.WIN);    // 동점 -> 공동 1위
        assertResult(rows.get("guest2"), 0, 0, 3, GameResult.LOSE);   // 1, 1, 다음은 3위
    }

    @Test
    @DisplayName("아무도 못 맞힌 판은 전원 0점 공동 1위지만 승리로 치지 않는다")
    void nobodyScoredIsNotAWin() {
        skipCurrent(host, guest);
        skipCurrent(host, guest);
        skipCurrent(host, guest);

        Map<String, GameRecordPlayer> rows = rowsByNickname(singleRecord());
        assertThat(rows.values()).allMatch(r -> r.getResult() == GameResult.LOSE);
        assertResult(rows.get("guest2"), 0, 0, 1, GameResult.LOSE);
    }

    @Test
    @DisplayName("게임이 끝난 뒤 들어온 정답·스킵은 기록을 더 만들지 않는다")
    void endedGameIsRecordedOnce() {
        answerCurrent(guest);
        answerCurrent(guest);
        answerCurrent(guest);   // 마지막 곡 -> 종료

        ChatMessageDto late = gamePlayService.checkAnswer(message(host, "셋"));
        nextRequest();

        assertThat(late.getType()).isEqualTo("TALK");
        assertThat(em.createQuery("select count(r) from GameRecord r", Long.class).getSingleResult()).isEqualTo(1);
        assertResult(rowsByNickname(singleRecord()).get("guest"), 30, 3, 1, GameResult.WIN);
    }

    @Test
    @DisplayName("누적 통계: 두 판 뒤 판수·1위 횟수·총점·최고점·정답률·장르별 값이 원본 기록 GROUP BY 결과와 같다")
    void statsMatchRawRecords() {
        // 1판: guest 2곡, host 1곡 -> guest 단독 1위
        answerCurrent(guest);
        answerCurrent(host);
        answerCurrent(guest);

        // 2판: host 3곡
        assertThat(gamePlayService.processStart(message(host, "시작")).getType()).isEqualTo("START");
        nextRequest();
        answerCurrent(host);
        answerCurrent(host);
        answerCurrent(host);

        // 기대값 직접 확인
        MuzikUserStats hostStats = muzikStats(host);
        assertThat(hostStats.getTotalScore()).isEqualTo(40);
        assertThat(hostStats.getBestScore()).isEqualTo(30);
        assertThat(hostStats.getCorrectCount()).isEqualTo(4);
        assertThat(hostStats.getMusicCount()).as("3곡 × 2판").isEqualTo(6);
        UserGameStats hostGames = em.createQuery(
                "select s from UserGameStats s where s.user.id = :u and s.gameType = :t", UserGameStats.class)
                .setParameter("u", host.getId()).setParameter("t", RoomType.muzik).getSingleResult();
        assertThat(hostGames.getPlays()).isEqualTo(2);
        assertThat(hostGames.getWins()).isEqualTo(1);

        // 모든 유저에 대해 집계 테이블 == 원본 GROUP BY
        List<Object[]> raw = em.createQuery("""
                select rp.user.id, sum(r.score), max(r.score), sum(r.correctCount), sum(d.musicCount)
                from MuzikPlayerResult r join r.recordPlayer rp
                join MuzikRecordDetail d on d.id = rp.record.id
                group by rp.user.id
                """, Object[].class).getResultList();
        assertThat(raw).hasSize(3);
        for (Object[] row : raw) {
            MuzikUserStats stats = em.createQuery("select s from MuzikUserStats s where s.user.id = :u", MuzikUserStats.class)
                    .setParameter("u", row[0]).getSingleResult();
            assertThat(stats.getTotalScore()).isEqualTo(((Number) row[1]).longValue());
            assertThat(stats.getBestScore()).isEqualTo(((Number) row[2]).intValue());
            assertThat(stats.getCorrectCount()).isEqualTo(((Number) row[3]).intValue());
            assertThat(stats.getMusicCount()).isEqualTo(((Number) row[4]).intValue());
        }

        List<Object[]> rawGenre = em.createQuery("""
                select rp.user.id, d.genre, count(r), sum(r.correctCount), sum(d.musicCount)
                from MuzikPlayerResult r join r.recordPlayer rp
                join MuzikRecordDetail d on d.id = rp.record.id
                group by rp.user.id, d.genre
                """, Object[].class).getResultList();
        for (Object[] row : rawGenre) {
            MuzikGenreStats stats = em.createQuery(
                    "select s from MuzikGenreStats s where s.user.id = :u and s.genre = :g", MuzikGenreStats.class)
                    .setParameter("u", row[0]).setParameter("g", row[1]).getSingleResult();
            assertThat(stats.getPlays()).isEqualTo(((Number) row[2]).intValue());
            assertThat(stats.getCorrectCount()).isEqualTo(((Number) row[3]).intValue());
            assertThat(stats.getMusicCount()).isEqualTo(((Number) row[4]).intValue());
        }
    }

    // ---- helpers ----

    private MuzikUserStats muzikStats(Users user) {
        return em.createQuery("select s from MuzikUserStats s where s.user.id = :u", MuzikUserStats.class)
                .setParameter("u", user.getId()).getSingleResult();
    }

    /** 지금 나오는 곡의 정답을 user 가 입력 */
    private void answerCurrent(Users user) {
        String title = currentTitle();
        ChatMessageDto result = gamePlayService.checkAnswer(message(user, title));
        assertThat(result.getType()).isIn("ANSWER_AND_NEXT", "GAME_END");
        nextRequest();
    }

    private void skipCurrent(Users... voters) {
        for (Users voter : voters) {
            gamePlayService.processSkip(message(voter, "스킵"));
        }
        nextRequest();
    }

    private String currentTitle() {
        return gamePlayService.currentMusicTitle(roomId);
    }

    private GameRecord singleRecord() {
        return em.createQuery("select r from GameRecord r", GameRecord.class).getSingleResult();
    }

    private Map<String, GameRecordPlayer> rowsByNickname(GameRecord record) {
        return recordPlayerRepository.findByRecordId(record.getId()).stream()
                .collect(Collectors.toMap(r -> r.getUser().getNickname(), Function.identity()));
    }

    private void assertResult(GameRecordPlayer row, int score, int correct, int ranking, GameResult result) {
        MuzikPlayerResult detail = em.find(MuzikPlayerResult.class, row.getId());
        assertThat(detail.getScore()).isEqualTo(score);
        assertThat(detail.getCorrectCount()).isEqualTo(correct);
        assertThat(detail.getRanking()).isEqualTo(ranking);
        assertThat(row.getResult()).isEqualTo(result);
    }

    private ChatMessageDto message(Users sender, String text) {
        ChatMessageDto message = new ChatMessageDto();
        message.setRoomId(roomId);
        message.setSenderId(sender.getId());
        message.setSender(sender.getNickname());
        message.setMessage(text);
        return message;
    }

    private Users newUser(String name) {
        Users user = Users.builder().loginId(name).password("pw").nickname(name).build();
        user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.ONLINE).build());
        em.persist(user);
        return user;
    }

    private void nextRequest() {
        em.flush();
        em.clear();
    }
}
