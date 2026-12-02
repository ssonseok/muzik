package son.suck.muzik.service;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import son.suck.muzik.repository.GameParticipantRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * QA 시나리오: 게임 도중 참가자 이탈
 *
 * 실제 JPA(H2) + 실제 마피아 서비스·단계 타이머 서비스로 게임을 진행하고,
 * 단계 타이머(ThreadPoolTaskScheduler)만 가짜로 바꿔 예약된 작업을 직접 실행한다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:perf;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({MafiaRoomServiceImpl.class, MafiaPlayServiceImpl.class, MafiaPhaseServiceImpl.class,
        MafiaRoomEventListener.class, RoomService.class, UserActivityService.class})
class MafiaLeaveDuringGameTest {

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
    private final List<Runnable> scheduled = new ArrayList<>();

    private Long roomId;

    @BeforeEach
    void setUp() {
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

    @Test
    @DisplayName("[재현] 마피아가 지목한 대상이 밤 도중 나가면, 밤 결과 계산에서 예외가 나고 낮 단계가 예약되지 않아 게임이 멈춘다")
    void mafiaTargetLeavesDuringNight_gameStalls() {
        GameParticipant mafia = withRole(Mafia_Role.MAFIA);
        GameParticipant target = firstNonMafia();

        mafiaPlayService.processNightAction(mafia.getUser().getId(),
                nightAction(target.getId(), MafiaNightActionRequestDto.ActionType.MAFIA_KILL));

        mafiaRoomService.leaveRoom(roomId, target.getUser().getId());   // 지목된 사람이 [나가기]
        nextRequest();

        int scheduledBeforeNightEnd = scheduled.size();

        // 밤 30초 끝 -> 결과 계산: 지목된 참가자가 삭제되어 조회 실패
        assertThatThrownBy(this::runLatestScheduled)
                .hasMessageContaining("마피아 타겟 참여자 정보를 찾을 수 없습니다");

        // 다음 단계(낮)가 예약되지 않음 = 게임이 밤에서 영원히 멈춤
        assertThat(scheduled).hasSize(scheduledBeforeNightEnd);
    }

    // ===== helpers =====

    private void runLatestScheduled() {
        scheduled.get(scheduled.size() - 1).run();
    }

    private MafiaNightActionRequestDto nightAction(Long targetParticipantId, MafiaNightActionRequestDto.ActionType type) {
        MafiaNightActionRequestDto dto = new MafiaNightActionRequestDto();
        ReflectionTestUtils.setField(dto, "roomId", roomId);
        ReflectionTestUtils.setField(dto, "targetId", targetParticipantId);
        ReflectionTestUtils.setField(dto, "actionType", type);
        return dto;
    }

    private List<GameParticipant> participants() {
        return participantRepository.findByGameRoomIdWithUser(roomId);
    }

    private GameParticipant withRole(Mafia_Role role) {
        return participants().stream().filter(p -> p.getMafiaRole() == role).findFirst().orElseThrow();
    }

    private GameParticipant firstNonMafia() {
        return participants().stream().filter(p -> p.getMafiaRole() != Mafia_Role.MAFIA).findFirst().orElseThrow();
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
