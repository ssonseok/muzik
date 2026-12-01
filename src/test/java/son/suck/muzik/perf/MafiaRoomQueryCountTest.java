package son.suck.muzik.perf;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import son.suck.muzik.domain.*;
import son.suck.muzik.service.MafiaPlayService;
import son.suck.muzik.service.MafiaRoomService;
import son.suck.muzik.service.MafiaRoomServiceImpl;
import son.suck.muzik.service.UserActivityService;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 마피아 방 "입장 1회"가 서버 전체에 일으키는 쿼리 수 측정
 *
 * 시나리오: 11명이 있는 방에 1명이 입장 -> 12명
 * - 서버: joinRoom 처리
 * - 서버가 방 전체에 "UPDATE" 방송 -> 12명의 브라우저가 각자
 *   GET /participants + GET /my-info 를 다시 호출 (mafiaRoom.js 참가자 구독 핸들러)
 *
 * H2 인메모리 DB 사용 -> 누가 실행해도 같은 숫자가 나오는 재현 가능한 지표
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:perf;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({MafiaRoomServiceImpl.class, UserActivityService.class})
class MafiaRoomQueryCountTest {

    static final int ROOM_SIZE_AFTER_JOIN = 12;

    @Autowired
    EntityManager em;
    @Autowired
    MafiaRoomService mafiaRoomService;

    @MockitoBean
    SimpMessagingTemplate messagingTemplate;
    @MockitoBean
    MafiaPlayService mafiaPlayService;

    private QueryCounter counter;
    private Long roomId;
    private final List<Long> memberIds = new ArrayList<>();
    private Long joinerId;

    @BeforeEach
    void setUp() {
        counter = new QueryCounter(em);

        GameRoom room = GameRoom.miniGameRoomBuilder()
                .roomName("perf")
                .maxPlayers(ROOM_SIZE_AFTER_JOIN)
                .roomStatus("WAITING")
                .roomType(RoomType.mafia)
                .build();
        em.persist(room);
        roomId = room.getId();

        for (int i = 0; i < ROOM_SIZE_AFTER_JOIN - 1; i++) {
            Users user = newUser("member" + i);
            em.persist(GameParticipant.builder().user(user).gameRoom(room).isHost(i == 0).build());
            memberIds.add(user.getId());
        }
        joinerId = newUser("joiner").getId();

        em.flush();
        em.clear();
    }

    private Users newUser(String nickname) {
        Users user = Users.builder().loginId(nickname).password("pw").nickname(nickname).build();
        user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.OFFLINE).build());
        em.persist(user);
        return user;
    }

    @Test
    @DisplayName("측정: 마피아 방 입장 1회당 서버 전체 쿼리 수 (12명 방)")
    void measureJoinEvent() {
        long join = counter.count(() -> mafiaRoomService.joinRoom(roomId, joinerId));

        List<Long> everyone = new ArrayList<>(memberIds);
        everyone.add(joinerId);

        long participants = counter.count(() -> mafiaRoomService.getParticipants(roomId));
        long myInfo = counter.count(() -> mafiaRoomService.getMyInfo(roomId, memberIds.get(0)));

        // 방송을 받은 12명이 각자 다시 조회
        long refetchTotal = 0;
        for (Long userId : everyone) {
            refetchTotal += counter.count(() -> mafiaRoomService.getParticipants(roomId));
            refetchTotal += counter.count(() -> mafiaRoomService.getMyInfo(roomId, userId));
        }
        long httpRequests = everyone.size() * 2L;

        System.out.println();
        System.out.println("==== 마피아 방 입장 1회 (" + everyone.size() + "명 방) ====");
        System.out.println("joinRoom (서버)                 : " + join + " 쿼리");
        System.out.println("GET /participants (1회)         : " + participants + " 쿼리");
        System.out.println("GET /my-info (1회)              : " + myInfo + " 쿼리");
        System.out.println("클라이언트 재조회 HTTP 요청     : " + httpRequests + " 건");
        System.out.println("입장 1회 총 쿼리                : " + (join + refetchTotal) + " 쿼리");
        System.out.println();

        // [개선 전 기준값] 참가자 조회가 N+1 (1 + 참가자 수), 내 정보 조회도 지연 로딩으로 3쿼리
        assertThat(participants).isEqualTo(1 + ROOM_SIZE_AFTER_JOIN);
        assertThat(myInfo).isEqualTo(3);
        assertThat(join + refetchTotal).isEqualTo(198);
    }

    @Test
    @DisplayName("측정: 로비 방 목록 조회 쿼리 수 (방 20개)")
    void measureLobbyList() {
        for (int r = 0; r < 20; r++) {
            GameRoom room = GameRoom.miniGameRoomBuilder()
                    .roomName("lobby" + r).maxPlayers(8).roomStatus("WAITING").roomType(RoomType.mafia).build();
            em.persist(room);
            for (int i = 0; i < 4; i++) {
                em.persist(GameParticipant.builder().user(newUser("l" + r + "_" + i)).gameRoom(room).isHost(i == 0).build());
            }
        }

        long lobby = counter.count(() -> mafiaRoomService.getRoomList());

        System.out.println("==== 로비 방 목록 (방 21개) : " + lobby + " 쿼리 ====");
        // @EntityGraph(participants) 로 이미 한 번에 조회 중 -> N+1 아님 (회귀 방지용)
        assertThat(lobby).isEqualTo(1);
    }
}
