package son.suck.muzik.service;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.LiarChatMessage;
import son.suck.muzik.dto.LiarCreateRoomRequest;
import son.suck.muzik.dto.LiarGameEndMessage;
import son.suck.muzik.session.LiarGameState;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ScheduledFuture;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 라이어 게임 시나리오 테스트 공통 준비.
 * 실제 JPA(H2) + 실제 방·게임 서비스로 진행하고, 단계 타이머만 가짜로 바꿔 예약된 작업을 직접 실행한다.
 * 제시어는 카테고리 두 개(음식: 김치찌개·된장찌개, 동물: 강아지·고양이)만 넣어 둔다 (바보 모드는 같은 카테고리의 다른 단어를 받는다).
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:liargame;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({LiarRoomService.class, LiarRoomEventListener.class, LiarGameService.class, RoomService.class,
        UserActivityService.class, LiarRecordService.class, LiarGameTestSupport.SeededRandom.class})
abstract class LiarGameTestSupport {

    @TestConfiguration
    static class SeededRandom {
        @Bean
        Random liarRandom() {
            return new Random(42);
        }
    }

    @Autowired
    EntityManager em;
    @Autowired
    LiarRoomService liarRoomService;
    @Autowired
    LiarGameService liarGameService;

    @MockitoBean
    SimpMessagingTemplate messagingTemplate;
    @MockitoBean
    ThreadPoolTaskScheduler taskScheduler;

    final List<Runnable> scheduled = new ArrayList<>();
    /** 닉네임 -> 유저ID */
    final Map<String, Long> users = new LinkedHashMap<>();
    Long roomId;

    @BeforeEach
    void fakeTimerAndWords() {
        doAnswer(invocation -> {
            scheduled.add(invocation.getArgument(0));
            return mock(ScheduledFuture.class);
        }).when(taskScheduler).schedule(any(Runnable.class), any(Instant.class));

        em.persist(new LiarWord("음식", "김치찌개"));
        em.persist(new LiarWord("음식", "된장찌개"));
        em.persist(new LiarWord("동물", "강아지"));
        em.persist(new LiarWord("동물", "고양이"));
    }

    /** players 명이 모드 방에 모여 시작까지 (p0 이 방장) */
    void startGame(LiarMode mode, int players) {
        startGame(mode, players, null);
    }

    /** category 가 null 이면 매 판 무작위 */
    void startGame(LiarMode mode, int players, String category) {
        for (int i = 0; i < players; i++) {
            users.put("p" + i, newUser("p" + i));
        }
        LiarCreateRoomRequest request = new LiarCreateRoomRequest();
        request.setRoomName("qa");
        request.setMaxPlayers(8);
        request.setMode(mode);
        request.setCategory(category);
        roomId = liarRoomService.createRoom(request, users.get("p0")).getRoomId();
        users.values().stream().skip(1).forEach(id -> liarRoomService.joinRoom(roomId, id));
        nextRequest();

        liarGameService.start(roomId, users.get("p0"));
        nextRequest();
    }

    LiarGameState state() {
        return liarGameService.gameState(roomId);
    }

    void runLatestScheduled() {
        scheduled.get(scheduled.size() - 1).run();
        nextRequest();
    }

    /** 카드 확인 -> 모든 설명 차례 -> 토론 -> 투표 시작까지 시간을 흘려보낸다 */
    void skipToVote() {
        while (state().getPhase() != LiarPhase.VOTE) {
            runLatestScheduled();
        }
    }

    Long userOf(Long participantId) {
        return state().userOf(participantId);
    }

    Long participantWithRole(LiarRole role) {
        return state().findByRole(role);
    }

    List<Long> participantsWithRole(LiarRole role) {
        return state().getRoles().entrySet().stream().filter(e -> e.getValue() == role).map(Map.Entry::getKey).toList();
    }

    /** 모든 남은 사람이 target 에게 투표 (target 본인은 다른 사람에게) */
    void everyoneVotes(Long target) {
        Long other = state().activeParticipants().stream().filter(p -> !p.equals(target)).findFirst().orElseThrow();
        for (Long voter : state().activeParticipants()) {
            liarGameService.vote(roomId, userOf(voter), voter.equals(target) ? other : target);
        }
        nextRequest();
    }

    LiarCard cardOf(Long userId) {
        ArgumentCaptor<Object> card = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(userId)), eq("/queue/liar-card"), card.capture());
        return (LiarCard) card.getValue();
    }

    List<LiarChatMessage> chats() {
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate, atLeast(0)).convertAndSend(eq("/sub/room/" + roomId + "/chat"), payload.capture());
        return payload.getAllValues().stream().map(LiarChatMessage.class::cast).toList();
    }

    List<LiarGameEndMessage> gameEnds() {
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate, atLeast(0)).convertAndSend(eq("/sub/room/" + roomId + "/liar"), payload.capture());
        return payload.getAllValues().stream()
                .filter(LiarGameEndMessage.class::isInstance).map(LiarGameEndMessage.class::cast).toList();
    }

    RoomStatus roomStatus() {
        return em.find(GameRoom.class, roomId).getRoomStatus();
    }

    Long newUser(String name) {
        Users user = Users.builder().loginId(name).password("pw").nickname(name).build();
        user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.ONLINE).build());
        em.persist(user);
        return user.getId();
    }

    void nextRequest() {
        em.flush();
        em.clear();
    }
}
