package son.suck.muzik.service;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.MafiaCreateRoomRequestDto;
import son.suck.muzik.dto.MafiaNightActionRequestDto;
import son.suck.muzik.dto.MafiaVoteRequestDto;
import son.suck.muzik.repository.GameParticipantRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * 마피아 게임 시나리오 테스트 공통 준비.
 *
 * 실제 JPA(H2) + 실제 마피아 서비스·단계 타이머 서비스로 게임을 진행하고,
 * 단계 타이머(ThreadPoolTaskScheduler)만 가짜로 바꿔 예약된 작업을 직접 실행한다.
 * 각 테스트는 4인 게임(마피아1 경찰1 시민2)이 시작되어 첫 밤이 된 상태에서 출발한다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:leave;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({MafiaRoomServiceImpl.class, MafiaPlayServiceImpl.class, MafiaPhaseServiceImpl.class,
        MafiaRoomEventListener.class, RoomService.class, UserActivityService.class, MafiaRecordService.class})
abstract class MafiaGameTestSupport {

    @Autowired
    EntityManager em;
    @Autowired
    MafiaRoomService mafiaRoomService;
    @Autowired
    MafiaPlayService mafiaPlayService;
    @Autowired
    GameParticipantRepository participantRepository;

    @MockitoBean
    SimpMessagingTemplate messagingTemplate;
    @MockitoBean
    ThreadPoolTaskScheduler taskScheduler;

    /** 단계 타이머에 예약된 작업들 (시간이 되면 실행될 것) */
    final List<Runnable> scheduled = new ArrayList<>();

    Long roomId;

    @BeforeEach
    void startFourPlayerGame() {
        doAnswer(invocation -> {
            scheduled.add(invocation.getArgument(0));
            return mock(ScheduledFuture.class);
        }).when(taskScheduler).schedule(any(Runnable.class), any(Instant.class));

        Long host = newUser("host");
        MafiaCreateRoomRequestDto request = new MafiaCreateRoomRequestDto();
        request.setRoomName("qa");
        request.setMaxPlayers(4);
        roomId = mafiaRoomService.createRoom(request, host).getRoomId();
        for (String name : List.of("p1", "p2", "p3")) {
            mafiaRoomService.joinRoom(roomId, newUser(name));
        }
        nextRequest();

        mafiaRoomService.startGame(roomId, host);   // 직업 배정 + 대기 단계 타이머 예약
        nextRequest();
        runLatestScheduled();                        // 대기 10초 끝 -> 밤 시작 (밤 종료 타이머 예약)
        nextRequest();
    }

    void runLatestScheduled() {
        scheduled.get(scheduled.size() - 1).run();
    }

    MafiaNightActionRequestDto nightAction(Long targetParticipantId, MafiaNightActionRequestDto.ActionType type) {
        MafiaNightActionRequestDto dto = new MafiaNightActionRequestDto();
        ReflectionTestUtils.setField(dto, "roomId", roomId);
        ReflectionTestUtils.setField(dto, "targetId", targetParticipantId);
        ReflectionTestUtils.setField(dto, "actionType", type);
        return dto;
    }

    MafiaVoteRequestDto vote(Long targetParticipantId) {
        MafiaVoteRequestDto dto = new MafiaVoteRequestDto();
        ReflectionTestUtils.setField(dto, "roomId", roomId);
        ReflectionTestUtils.setField(dto, "targetId", targetParticipantId);
        return dto;
    }

    List<GameParticipant> participants() {
        return participantRepository.findByGameRoomIdWithUser(roomId);
    }

    GameParticipant withRole(Mafia_Role role) {
        return participants().stream().filter(p -> p.getMafiaRole() == role).findFirst().orElseThrow();
    }

    GameParticipant firstNonMafia() {
        return participants().stream().filter(p -> p.getMafiaRole() != Mafia_Role.MAFIA).findFirst().orElseThrow();
    }

    void leave(GameParticipant participant) {
        mafiaRoomService.leaveRoom(roomId, participant.getUser().getId());
        nextRequest();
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
