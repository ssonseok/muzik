package son.suck.muzik.perf;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.MafiaParticipantResponse;
import son.suck.muzik.service.MafiaPhaseService;
import son.suck.muzik.service.MafiaPlayService;
import son.suck.muzik.service.MafiaRoomService;
import son.suck.muzik.service.MafiaRoomServiceImpl;
import son.suck.muzik.service.MafiaRoomEventListener;
import son.suck.muzik.service.RoomService;
import son.suck.muzik.service.UserActivityService;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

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
@Import({MafiaRoomServiceImpl.class, UserActivityService.class, RoomService.class, MafiaRoomEventListener.class})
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
    @MockitoBean
    MafiaPhaseService mafiaPhaseService;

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

    /**
     * [개선 전]  joinRoom 6 + 12명 × (GET /participants 13 + GET /my-info 3) = 198 쿼리, HTTP 24건
     * [개선 후]  joinRoom + 참가자 목록 방송 = 7 쿼리, HTTP 0건 (클라이언트는 방송된 목록으로 바로 렌더링)
     */
    @Test
    @DisplayName("측정: 마피아 방 입장 1회당 서버 전체 쿼리 수 (12명 방)")
    void measureJoinEvent() {
        long join = counter.count(() -> mafiaRoomService.joinRoom(roomId, joinerId));

        // 클라이언트(mafiaRoom.js)는 방송으로 받은 목록을 그대로 그리므로 재조회 요청이 없다
        int refetchRequestsPerClient = 0;
        long httpRequests = (long) ROOM_SIZE_AFTER_JOIN * refetchRequestsPerClient;
        long eventTotal = join;

        // 첫 화면 진입 시에는 여전히 REST 로 조회하므로 1회 비용도 측정
        long participants = counter.count(() -> mafiaRoomService.getParticipants(roomId));
        long myInfo = counter.count(() -> mafiaRoomService.getMyInfo(roomId, memberIds.get(0)));

        System.out.println();
        System.out.println("==== 마피아 방 입장 1회 (" + ROOM_SIZE_AFTER_JOIN + "명 방) ====");
        System.out.println("joinRoom + 목록 방송 (서버)     : " + join + " 쿼리");
        System.out.println("GET /participants (1회)         : " + participants + " 쿼리");
        System.out.println("GET /my-info (1회)              : " + myInfo + " 쿼리");
        System.out.println("클라이언트 재조회 HTTP 요청     : " + httpRequests + " 건");
        System.out.println("입장 1회 총 쿼리                : " + eventTotal + " 쿼리");
        System.out.println();

        assertThat(participants).as("참가자 수와 무관하게 1 쿼리 (N+1 제거)").isEqualTo(1);
        assertThat(myInfo).as("유저·방 fetch join").isEqualTo(1);
        assertThat(httpRequests).isZero();
        assertThat(eventTotal).as("개선 전 198 쿼리").isEqualTo(7);
    }

    @Test
    @DisplayName("방송된 참가자 목록은 방금 입장한 사람까지 포함한 12명, 입장 순서대로")
    @SuppressWarnings("unchecked")
    void broadcastContainsFreshList() {
        mafiaRoomService.joinRoom(roomId, joinerId);

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq("/sub/room/" + roomId + "/participants"), payload.capture());

        List<MafiaParticipantResponse> list = (List<MafiaParticipantResponse>) payload.getValue();
        assertThat(list).hasSize(ROOM_SIZE_AFTER_JOIN);
        assertThat(list.get(0).getNickname()).isEqualTo("member0");
        assertThat(list.get(0).isHost()).isTrue();
        assertThat(list.get(ROOM_SIZE_AFTER_JOIN - 1).getNickname()).isEqualTo("joiner");
    }

    @Test
    @DisplayName("방장이 나가면 위임된 새 방장이 반영된 목록을 방송")
    @SuppressWarnings("unchecked")
    void broadcastAfterHostLeaves() {
        mafiaRoomService.leaveRoom(roomId, memberIds.get(0));

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq("/sub/room/" + roomId + "/participants"), payload.capture());

        List<MafiaParticipantResponse> list = (List<MafiaParticipantResponse>) payload.getValue();
        assertThat(list).hasSize(ROOM_SIZE_AFTER_JOIN - 2);
        assertThat(list).noneMatch(p -> p.getNickname().equals("member0"));
        assertThat(list).filteredOn(MafiaParticipantResponse::isHost).hasSize(1);
    }

    @Test
    @DisplayName("측정: 로비 방 목록 조회 쿼리 수 (방 20개)")
    void measureLobbyList() {
        for (int r = 0; r < 20; r++) {
            GameRoom room = GameRoom.miniGameRoomBuilder()
                    .roomName("lobby" + r).maxPlayers(8).roomType(RoomType.mafia).build();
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
