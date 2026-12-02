package son.suck.muzik.service;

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
import org.springframework.test.util.ReflectionTestUtils;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.ChatMessageDto;
import son.suck.muzik.dto.CreateRoomRequest;
import son.suck.muzik.dto.GameRoomResponse;
import son.suck.muzik.dto.MafiaCreateRoomRequestDto;
import son.suck.muzik.dto.MafiaParticipantResponse;
import son.suck.muzik.dto.MafiaRoomResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 노래퀴즈·마피아 방의 생성/입장/퇴장 동작 고정 테스트 (H2, 실제 JPA 흐름)
 *
 * 두 게임에 중복 구현된 방 관리 로직을 공통 모듈로 합치기 전에,
 * 현재 동작을 그대로 기록해 두고 리팩터링 후에도 같은 결과가 나오는지 확인한다.
 * 각 단계 사이에 영속성 컨텍스트를 비워 실제 요청(요청마다 새 컨텍스트)처럼 DB에서 다시 읽는다.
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
@Import({GameRoomServiceImpl.class, MafiaRoomServiceImpl.class, UserActivityService.class, RoomService.class,
        MuzikRoomEventListener.class, MafiaRoomEventListener.class})
class RoomLifecycleTest {

    @Autowired
    EntityManager em;
    @Autowired
    GameRoomService muzik;
    @Autowired
    MafiaRoomService mafia;
    @Autowired
    RoomService roomService;

    @MockitoBean
    SimpMessagingTemplate messagingTemplate;
    @MockitoBean
    MafiaPlayService mafiaPlayService;
    @MockitoBean
    MafiaPhaseService mafiaPhaseService;
    @MockitoBean
    GamePlayService gamePlayService;

    private Long a, b, c;

    @BeforeEach
    void setUp() {
        a = newUser("a");
        b = newUser("b");
        c = newUser("c");
        nextRequest();
    }

    // ===== 생성 =====

    @Test
    @DisplayName("[노래퀴즈] 방 생성: 방장 참가 + 방장 상태 '방 입장' + 노래퀴즈 대기 목록에만 노출")
    void muzikCreate() {
        Long roomId = createMuzik(a, 4);

        assertParticipants(roomId, "a");
        assertHost(roomId, "a");
        assertInRoom(a, roomId);
        assertThat(muzik.getWaitingRooms()).extracting(GameRoomResponse::getRoomId).contains(roomId);
        assertThat(mafia.getRoomList()).extracting(MafiaRoomResponse::getRoomId).doesNotContain(roomId);
    }

    @Test
    @DisplayName("[마피아] 방 생성: 방장 참가 + 방장 상태 '방 입장' + 마피아 대기 목록에만 노출")
    void mafiaCreate() {
        Long roomId = createMafia(a, 4);

        assertParticipants(roomId, "a");
        assertHost(roomId, "a");
        assertInRoom(a, roomId);
        assertThat(mafia.getRoomList()).extracting(MafiaRoomResponse::getRoomId).contains(roomId);
        assertThat(muzik.getWaitingRooms()).extracting(GameRoomResponse::getRoomId).doesNotContain(roomId);
    }

    // ===== 입장 =====

    @Test
    @DisplayName("[노래퀴즈] 입장: 참가자 추가 + 상태 '방 입장'")
    void muzikJoin() {
        Long roomId = createMuzik(a, 4);
        muzik.enterRoom(roomId, b);
        nextRequest();

        assertParticipants(roomId, "a", "b");
        assertHost(roomId, "a");
        assertInRoom(b, roomId);
    }

    @Test
    @DisplayName("[마피아] 입장: 참가자 추가 + 상태 '방 입장'")
    void mafiaJoin() {
        Long roomId = createMafia(a, 4);
        mafia.joinRoom(roomId, b);
        nextRequest();

        assertParticipants(roomId, "a", "b");
        assertHost(roomId, "a");
        assertInRoom(b, roomId);
    }

    @Test
    @DisplayName("[노래퀴즈] 이미 들어간 방에 다시 입장하면 아무 일 없이 성공 (참가자 중복 없음)")
    void muzikJoinTwice() {
        Long roomId = createMuzik(a, 4);
        muzik.enterRoom(roomId, b);
        nextRequest();
        muzik.enterRoom(roomId, b);
        nextRequest();

        assertParticipants(roomId, "a", "b");
    }

    @Test
    @DisplayName("[마피아] 이미 들어간 방에 다시 입장하면 아무 일 없이 성공 (변경: 기존엔 오류 -> 노래퀴즈와 통일)")
    void mafiaJoinTwice() {
        Long roomId = createMafia(a, 4);
        mafia.joinRoom(roomId, b);
        nextRequest();
        mafia.joinRoom(roomId, b);
        nextRequest();

        assertParticipants(roomId, "a", "b");
    }

    @Test
    @DisplayName("[노래퀴즈] 정원이 차면 입장 불가")
    void muzikFull() {
        Long roomId = createMuzik(a, 2);
        muzik.enterRoom(roomId, b);
        nextRequest();

        assertThatThrownBy(() -> muzik.enterRoom(roomId, c)).isInstanceOf(RuntimeException.class);
        nextRequest();
        assertParticipants(roomId, "a", "b");
    }

    @Test
    @DisplayName("[마피아] 정원이 차면 입장 불가")
    void mafiaFull() {
        Long roomId = createMafia(a, 4);
        mafia.joinRoom(roomId, b);
        mafia.joinRoom(roomId, c);
        mafia.joinRoom(roomId, newUser("d"));
        nextRequest();

        Long e = newUser("e");
        assertThatThrownBy(() -> mafia.joinRoom(roomId, e)).isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("[노래퀴즈] 게임 중인 방은 입장 불가 + 대기 목록에서 빠짐")
    void muzikJoinPlaying() {
        Long roomId = createMuzik(a, 4);
        em.find(GameRoom.class, roomId).updateStatus(RoomStatus.PLAYING);
        nextRequest();

        assertThatThrownBy(() -> muzik.enterRoom(roomId, b)).isInstanceOf(IllegalStateException.class);
        assertThat(muzik.getWaitingRooms()).extracting(GameRoomResponse::getRoomId).doesNotContain(roomId);
    }

    @Test
    @DisplayName("[마피아] 게임 중인 방은 입장 불가 + 대기 목록에서 빠짐")
    void mafiaJoinPlaying() {
        Long roomId = createMafia(a, 4);
        em.find(GameRoom.class, roomId).updateStatus(RoomStatus.PLAYING);
        nextRequest();

        assertThatThrownBy(() -> mafia.joinRoom(roomId, b)).isInstanceOf(IllegalStateException.class);
        assertThat(mafia.getRoomList()).extracting(MafiaRoomResponse::getRoomId).doesNotContain(roomId);
    }

    @Test
    @DisplayName("없는 방 입장은 오류")
    void joinMissingRoom() {
        assertThatThrownBy(() -> muzik.enterRoom(999_999L, a)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> mafia.joinRoom(999_999L, a)).isInstanceOf(IllegalArgumentException.class);
    }

    // ===== 퇴장 =====

    @Test
    @DisplayName("[노래퀴즈] 일반 참가자 퇴장: 참가자 삭제 + 상태 '온라인' + 방장 유지")
    void muzikLeave() {
        Long roomId = createMuzik(a, 4);
        muzik.enterRoom(roomId, b);
        nextRequest();
        muzik.leaveRoom(roomId, b);
        nextRequest();

        assertParticipants(roomId, "a");
        assertHost(roomId, "a");
        assertOnline(b);
    }

    @Test
    @DisplayName("[마피아] 일반 참가자 퇴장: 참가자 삭제 + 상태 '온라인' + 방장 유지")
    void mafiaLeave() {
        Long roomId = createMafia(a, 4);
        mafia.joinRoom(roomId, b);
        nextRequest();
        mafia.leaveRoom(roomId, b);
        nextRequest();
        verify(messagingTemplate, never()).convertAndSend(eq("/sub/room/" + roomId + "/game"), any(Object.class)); // 대기실 퇴장은 탈주 안내 없음

        assertParticipants(roomId, "a");
        assertHost(roomId, "a");
        assertOnline(b);
    }

    @Test
    @DisplayName("[노래퀴즈] 방장 퇴장: 가장 먼저 들어온 사람에게 방장 위임")
    void muzikHostLeave() {
        Long roomId = createMuzik(a, 4);
        muzik.enterRoom(roomId, b);
        muzik.enterRoom(roomId, c);
        nextRequest();
        muzik.leaveRoom(roomId, a);
        nextRequest();

        assertParticipants(roomId, "b", "c");
        assertHost(roomId, "b");
        assertOnline(a);
    }

    @Test
    @DisplayName("[마피아] 방장 퇴장: 가장 먼저 들어온 사람에게 방장 위임")
    void mafiaHostLeave() {
        Long roomId = createMafia(a, 4);
        mafia.joinRoom(roomId, b);
        mafia.joinRoom(roomId, c);
        nextRequest();
        mafia.leaveRoom(roomId, a);
        nextRequest();

        assertParticipants(roomId, "b", "c");
        assertHost(roomId, "b");
        assertOnline(a);
    }

    @Test
    @DisplayName("[노래퀴즈] 마지막 사람이 나가면 방 삭제")
    void muzikLastLeave() {
        Long roomId = createMuzik(a, 4);
        muzik.leaveRoom(roomId, a);
        nextRequest();

        assertThat(em.find(GameRoom.class, roomId)).isNull();
        assertOnline(a);
    }

    @Test
    @DisplayName("[마피아] 마지막 사람이 나가면 방 삭제")
    void mafiaLastLeave() {
        Long roomId = createMafia(a, 4);
        mafia.leaveRoom(roomId, a);
        nextRequest();

        assertThat(em.find(GameRoom.class, roomId)).isNull();
        assertOnline(a);
    }

    @Test
    @DisplayName("[노래퀴즈] 참가하지 않은 방에서 퇴장하면 IllegalArgumentException (자동 퇴장 스케줄러가 '이미 나감'으로 처리)")
    void muzikLeaveNotParticipant() {
        Long roomId = createMuzik(a, 4);

        assertThatThrownBy(() -> muzik.leaveRoom(roomId, b)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("[마피아] 참가하지 않은 방에서 퇴장하면 IllegalArgumentException (변경: 기존 IllegalStateException -> 노래퀴즈와 통일)")
    void mafiaLeaveNotParticipant() {
        Long roomId = createMafia(a, 4);

        assertThatThrownBy(() -> mafia.leaveRoom(roomId, b)).isInstanceOf(IllegalArgumentException.class);
    }

    // ===== 방송 (RoomChangedEvent -> 게임별 리스너) =====

    @Test
    @DisplayName("[노래퀴즈] 생성·입장·퇴장마다 로비 목록 방송, 인원 수는 방금 바뀐 값")
    void muzikLobbyBroadcast() {
        Long roomId = createMuzik(a, 4);
        assertThat(lastLobbyPlayers(roomId)).isEqualTo(1);

        muzik.enterRoom(roomId, b);
        nextRequest();
        assertThat(lastLobbyPlayers(roomId)).isEqualTo(2);

        muzik.leaveRoom(roomId, b);
        nextRequest();
        assertThat(lastLobbyPlayers(roomId)).isEqualTo(1);

        muzik.leaveRoom(roomId, a);
        nextRequest();
        assertThat(lastLobbyPlayers(roomId)).as("방 삭제 후 로비에서 사라짐").isNull();
        verify(messagingTemplate, times(4)).convertAndSend(eq("/topic/lobby"), any(Object.class));
    }

    @Test
    @DisplayName("[노래퀴즈] 이미 들어간 방 재입장은 방 구성이 그대로라 방송 없음")
    void muzikRejoinNoBroadcast() {
        Long roomId = createMuzik(a, 4);
        clearInvocations(messagingTemplate);

        muzik.enterRoom(roomId, a);

        verifyNoInteractions(messagingTemplate);
    }

    @Test
    @DisplayName("[노래퀴즈] 퇴장하면 방 채팅에 '○○님이 퇴장하셨습니다' 안내 ([나가기]·연결 끊김 공통)")
    void muzikLeaveNotice() {
        Long roomId = createMuzik(a, 4);
        muzik.enterRoom(roomId, b);
        nextRequest();
        clearInvocations(messagingTemplate);

        muzik.leaveRoom(roomId, b);

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq("/topic/rooms/" + roomId), payload.capture());
        ChatMessageDto notice = (ChatMessageDto) payload.getValue();
        assertThat(notice.getType()).isEqualTo("LEAVE");
        assertThat(notice.getMessage()).isEqualTo("b님이 퇴장하셨습니다.");
    }

    @Test
    @DisplayName("자동 퇴장 판단용 스냅샷: 방 종류·상태·참가자, 없는 방은 empty")
    void snapshot() {
        Long roomId = createMafia(a, 4);
        mafia.joinRoom(roomId, b);
        nextRequest();

        assertThat(roomService.snapshot(roomId)).hasValueSatisfying(s -> {
            assertThat(s.roomType()).isEqualTo(RoomType.mafia);
            assertThat(s.status()).isEqualTo(RoomStatus.WAITING);
            assertThat(s.participantIds()).containsExactlyInAnyOrder(a, b);
        });
        assertThat(roomService.snapshot(999_999L)).isEmpty();
    }

    @Test
    @DisplayName("[마피아] 입장·퇴장 시 방 참가자 목록 방송, 생성·방 삭제 때는 없음, 노래퀴즈 로비에는 영향 없음")
    @SuppressWarnings("unchecked")
    void mafiaParticipantsBroadcast() {
        Long roomId = createMafia(a, 4);
        verifyNoInteractions(messagingTemplate);

        mafia.joinRoom(roomId, b);
        nextRequest();
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq("/sub/room/" + roomId + "/participants"), payload.capture());
        assertThat((List<MafiaParticipantResponse>) payload.getValue())
                .extracting(MafiaParticipantResponse::getNickname).containsExactly("a", "b");

        clearInvocations(messagingTemplate);
        mafia.leaveRoom(roomId, a);
        nextRequest();
        verify(messagingTemplate).convertAndSend(eq("/sub/room/" + roomId + "/participants"), payload.capture());
        assertThat((List<MafiaParticipantResponse>) payload.getValue())
                .as("방장 위임 반영").singleElement()
                .satisfies(p -> assertThat(p.isHost()).isTrue());

        clearInvocations(messagingTemplate);
        mafia.leaveRoom(roomId, b);
        verifyNoInteractions(messagingTemplate);
    }

    // ===== helpers =====

    /** 마지막 로비 방송에서 해당 방의 인원 수 (방이 목록에 없으면 null) */
    @SuppressWarnings("unchecked")
    private Integer lastLobbyPlayers(Long roomId) {
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate, atLeastOnce()).convertAndSend(eq("/topic/lobby"), payload.capture());
        List<GameRoomResponse> rooms = (List<GameRoomResponse>) payload.getValue();
        return rooms.stream()
                .filter(r -> r.getRoomId().equals(roomId))
                .map(GameRoomResponse::getCurrentPlayers)
                .findFirst()
                .orElse(null);
    }

    private Long createMuzik(Long host, int capacity) {
        CreateRoomRequest request = new CreateRoomRequest();
        ReflectionTestUtils.setField(request, "roomName", "muzik-room");
        ReflectionTestUtils.setField(request, "maxPlayers", capacity);
        ReflectionTestUtils.setField(request, "genre", "KPOP");
        ReflectionTestUtils.setField(request, "startYear", 2000);
        ReflectionTestUtils.setField(request, "endYear", 2024);
        ReflectionTestUtils.setField(request, "musicCount", 5);
        Long roomId = muzik.createRoom(request, host).getRoomId();
        nextRequest();
        return roomId;
    }

    private Long createMafia(Long host, int capacity) {
        MafiaCreateRoomRequestDto request = new MafiaCreateRoomRequestDto();
        request.setRoomName("mafia-room");
        request.setMaxPlayers(capacity);
        Long roomId = mafia.createRoom(request, host).getRoomId();
        nextRequest();
        return roomId;
    }

    private Long newUser(String name) {
        Users user = Users.builder().loginId(name).password("pw").nickname(name).build();
        user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.ONLINE).build());
        em.persist(user);
        return user.getId();
    }

    /** 요청 경계: 변경을 DB에 반영하고 1차 캐시를 비움 */
    private void nextRequest() {
        em.flush();
        em.clear();
    }

    private List<GameParticipant> participants(Long roomId) {
        return em.createQuery(
                        "select gp from GameParticipant gp join fetch gp.user where gp.gameRoom.id = :id order by gp.id",
                        GameParticipant.class)
                .setParameter("id", roomId)
                .getResultList();
    }

    private void assertParticipants(Long roomId, String... nicknames) {
        assertThat(participants(roomId)).extracting(p -> p.getUser().getNickname()).containsExactly(nicknames);
    }

    private void assertHost(Long roomId, String nickname) {
        assertThat(participants(roomId)).filteredOn(GameParticipant::isHost)
                .extracting(p -> p.getUser().getNickname()).containsExactly(nickname);
    }

    private void assertInRoom(Long userId, Long roomId) {
        UserStatus status = em.find(UserStatus.class, userId);
        assertThat(status.getStatus()).isEqualTo(UserOnlineStatus.IN_ROOM);
        assertThat(status.getCurrentRoomId()).isEqualTo(roomId);
    }

    private void assertOnline(Long userId) {
        UserStatus status = em.find(UserStatus.class, userId);
        assertThat(status.getStatus()).isEqualTo(UserOnlineStatus.ONLINE);
        assertThat(status.getCurrentRoomId()).isNull();
    }
}
