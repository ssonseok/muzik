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
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.LiarCreateRoomRequest;
import son.suck.muzik.dto.LiarParticipantResponse;
import son.suck.muzik.dto.LiarRoomResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

/**
 * 라이어 방: 공통 RoomService 위에 모드 설정만 얹었는지 (생성·목록·입장·퇴장·삭제)
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:liarroom;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({LiarRoomService.class, LiarRoomEventListener.class, RoomService.class, UserActivityService.class})
class LiarRoomServiceTest {

    @Autowired
    EntityManager em;
    @Autowired
    LiarRoomService liarRoomService;

    @MockitoBean
    SimpMessagingTemplate messagingTemplate;
    @MockitoBean
    LiarGameService liarGameService;

    Long host;
    Long guest;

    @BeforeEach
    void setUp() {
        host = newUser("host");
        guest = newUser("guest");
        nextRequest();
    }

    @Test
    @DisplayName("방 생성: 공통 game_room(liar) + 라이어 설정(모드)이 저장되고 목록에 모드가 보인다")
    void createAndList() {
        LiarRoomResponse created = liarRoomService.createRoom(request("바보방", 6, LiarMode.FOOL), host);
        nextRequest();

        GameRoom room = em.find(GameRoom.class, created.getRoomId());
        assertThat(room.getRoomType()).isEqualTo(RoomType.liar);
        assertThat(em.find(LiarRoomConfig.class, created.getRoomId()).getMode()).isEqualTo(LiarMode.FOOL);

        List<LiarRoomResponse> list = liarRoomService.getRoomList();
        assertThat(list).singleElement().satisfies(r -> {
            assertThat(r.getModeName()).isEqualTo("바보");
            assertThat(r.getCurrentPlayers()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("방 하나 조회: 이름·모드·인원, 라이어 방이 아니면 거부")
    void getRoom() {
        Long roomId = liarRoomService.createRoom(request("조회방", 5, LiarMode.SPY), host).getRoomId();
        nextRequest();

        LiarRoomResponse room = liarRoomService.getRoom(roomId);
        assertThat(room.getRoomName()).isEqualTo("조회방");
        assertThat(room.getMode()).isEqualTo(LiarMode.SPY);
        assertThatThrownBy(() -> liarRoomService.getRoom(999999L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("방장이 카테고리를 정하면 방에 저장되고 목록에 보인다 (정하지 않으면 랜덤)")
    void createWithCategory() {
        em.persist(new LiarWord("음식", "김치찌개"));
        em.persist(new LiarWord("음식", "된장찌개"));

        LiarCreateRoomRequest withCategory = request("음식방", 5, LiarMode.NORMAL);
        withCategory.setCategory("음식");
        LiarRoomResponse fixed = liarRoomService.createRoom(withCategory, host);
        LiarRoomResponse random = liarRoomService.createRoom(request("랜덤방", 5, LiarMode.NORMAL), guest);
        nextRequest();

        assertThat(fixed.getCategory()).isEqualTo("음식");
        assertThat(fixed.getCategoryName()).isEqualTo("음식");
        assertThat(random.getCategory()).isNull();
        assertThat(random.getCategoryName()).isEqualTo("랜덤");
        assertThat(liarRoomService.getRoomList()).extracting(LiarRoomResponse::getCategoryName)
                .containsExactlyInAnyOrder("음식", "랜덤");
        assertThat(liarRoomService.getRoom(fixed.getRoomId()).getCategory()).isEqualTo("음식");
        assertThat(liarRoomService.getCategories()).containsExactly("음식");
    }

    @Test
    @DisplayName("없는 카테고리, 바보 모드에서 단어가 1개뿐인 카테고리는 방을 만들 수 없다")
    void invalidCategoryRejected() {
        em.persist(new LiarWord("외톨이", "하나뿐"));

        LiarCreateRoomRequest unknown = request("방1", 5, LiarMode.NORMAL);
        unknown.setCategory("없는카테고리");
        assertThatThrownBy(() -> liarRoomService.createRoom(unknown, host))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("카테고리");

        LiarCreateRoomRequest tooFew = request("방2", 5, LiarMode.FOOL);
        tooFew.setCategory("외톨이");
        assertThatThrownBy(() -> liarRoomService.createRoom(tooFew, host)).isInstanceOf(IllegalArgumentException.class);

        LiarCreateRoomRequest normalOk = request("방3", 5, LiarMode.NORMAL);
        normalOk.setCategory("외톨이");   // 일반 모드는 단어 1개면 충분
        assertThat(liarRoomService.createRoom(normalOk, host).getCategory()).isEqualTo("외톨이");
    }

    @Test
    @DisplayName("스파이 모드는 정원을 5명 미만으로 만들 수 없다")
    void spyModeNeedsFive() {
        assertThatThrownBy(() -> liarRoomService.createRoom(request("스파이방", 4, LiarMode.SPY), host))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("5명");
    }

    @Test
    @DisplayName("입장하면 참가자 목록을 방송한다 (역할 정보 없음)")
    @SuppressWarnings("unchecked")
    void joinBroadcastsParticipantsWithoutRole() {
        Long roomId = liarRoomService.createRoom(request("방", 5, LiarMode.NORMAL), host).getRoomId();
        nextRequest();

        liarRoomService.joinRoom(roomId, guest);

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate, atLeastOnce()).convertAndSend(eq("/sub/room/" + roomId + "/participants"), payload.capture());
        List<LiarParticipantResponse> participants = (List<LiarParticipantResponse>) payload.getValue();
        assertThat(participants).extracting(LiarParticipantResponse::nickname).containsExactly("host", "guest");
        assertThat(LiarParticipantResponse.class.getRecordComponents())
                .as("참가자 방송에 역할 필드가 없어야 바보·라이어가 드러나지 않는다")
                .noneMatch(c -> c.getName().toLowerCase().contains("role"));
    }

    @Test
    @DisplayName("마지막 사람이 나가면 방과 라이어 설정이 함께 삭제된다")
    void lastLeaveDeletesRoomAndConfig() {
        Long roomId = liarRoomService.createRoom(request("방", 5, LiarMode.SPY), host).getRoomId();
        nextRequest();

        liarRoomService.leaveRoom(roomId, host);
        nextRequest();

        assertThat(em.find(GameRoom.class, roomId)).isNull();
        assertThat(em.find(LiarRoomConfig.class, roomId)).isNull();
    }

    private LiarCreateRoomRequest request(String name, int maxPlayers, LiarMode mode) {
        LiarCreateRoomRequest request = new LiarCreateRoomRequest();
        request.setRoomName(name);
        request.setMaxPlayers(maxPlayers);
        request.setMode(mode);
        return request;
    }

    private Long newUser(String name) {
        Users user = Users.builder().loginId(name).password("pw").nickname(name).build();
        user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.ONLINE).build());
        em.persist(user);
        return user.getId();
    }

    private void nextRequest() {
        em.flush();
        em.clear();
    }
}
