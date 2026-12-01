package son.suck.muzik.perf;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import son.suck.muzik.domain.*;
import son.suck.muzik.service.MafiaPhaseService;
import son.suck.muzik.service.MafiaPlayService;
import son.suck.muzik.service.MafiaRoomService;
import son.suck.muzik.service.MafiaRoomServiceImpl;
import son.suck.muzik.service.MafiaRoomEventListener;
import son.suck.muzik.service.RoomService;
import son.suck.muzik.service.UserActivityService;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

/**
 * 마피아 방 "입장 1회"의 서버 처리 시간 측정 (실제 MariaDB)
 *
 * 쿼리 수(198 -> 7)가 실제 처리 시간으로는 얼마나 차이 나는지 확인하기 위한 측정.
 * - 로컬 MariaDB(application.properties) 사용, 테스트 트랜잭션은 끝나면 롤백 -> DB에 흔적 없음
 * - 측정 범위: 서버의 서비스 + DB 처리 시간 (HTTP/JSON/네트워크 왕복은 제외)
 * - 클라이언트 재조회 여부는 서버가 방송한 내용으로 판단해 실제 동작을 그대로 재현
 *     "UPDATE" 문자열(개선 전) -> 12명이 각자 GET /participants + GET /my-info
 *     참가자 목록(개선 후)      -> 재조회 없음
 * - 각 요청 사이 영속성 컨텍스트를 비워 실제 HTTP 요청(요청마다 새 컨텍스트)과 같게 함
 *
 * 로컬 DB가 필요하므로 평소 테스트에서는 건너뛴다. 실행:
 *   PowerShell: $env:PERF_DB='true'; ./gradlew test --tests "son.suck.muzik.perf.MafiaJoinLatencyTest"
 */
@EnabledIfEnvironmentVariable(named = "PERF_DB", matches = "true")
@DataJpaTest(properties = {
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.format_sql=false",
        "spring.jpa.properties.hibernate.generate_statistics=false",
        "logging.level.org.hibernate.SQL=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({MafiaRoomServiceImpl.class, UserActivityService.class, RoomService.class, MafiaRoomEventListener.class})
class MafiaJoinLatencyTest {

    static final int ROOM_SIZE_AFTER_JOIN = 12;
    static final int WARMUP = 30;
    static final int ITERATIONS = 200;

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

    private volatile Object lastParticipantsBroadcast;

    @Test
    @DisplayName("측정: 12인 방 입장 1회 서버 처리 시간 (로컬 MariaDB)")
    void measureJoinLatency() {
        doAnswer(invocation -> {
            if (invocation.getArgument(0, String.class).endsWith("/participants")) {
                lastParticipantsBroadcast = invocation.getArgument(1);
            }
            return null;
        }).when(messagingTemplate).convertAndSend(anyString(), any(Object.class));

        // 기존 데이터와 겹치지 않는 이름 (롤백되므로 남지 않음)
        String prefix = "perf" + System.nanoTime() % 1_000_000 + "_";

        GameRoom room = GameRoom.miniGameRoomBuilder()
                .roomName(prefix + "room").maxPlayers(ROOM_SIZE_AFTER_JOIN)
                .roomType(RoomType.mafia).build();
        em.persist(room);
        Long roomId = room.getId();

        List<Long> members = new ArrayList<>();
        for (int i = 0; i < ROOM_SIZE_AFTER_JOIN - 1; i++) {
            Users user = newUser(prefix + "m" + i);
            em.persist(GameParticipant.builder().user(user).gameRoom(room).isHost(i == 0).build());
            members.add(user.getId());
        }
        Long joinerId = newUser(prefix + "joiner").getId();
        List<Long> everyone = new ArrayList<>(members);
        everyone.add(joinerId);

        em.flush();
        em.clear();

        long[] nanos = new long[ITERATIONS];
        boolean clientsRefetch = false;

        for (int i = 0; i < WARMUP + ITERATIONS; i++) {
            em.flush();
            em.clear();

            long start = System.nanoTime();

            mafiaRoomService.joinRoom(roomId, joinerId);
            em.flush();

            clientsRefetch = "UPDATE".equals(lastParticipantsBroadcast);
            if (clientsRefetch) {
                for (Long userId : everyone) {
                    em.clear();
                    mafiaRoomService.getParticipants(roomId);
                    em.clear();
                    mafiaRoomService.getMyInfo(roomId, userId);
                }
            }

            long elapsed = System.nanoTime() - start;
            if (i >= WARMUP) {
                nanos[i - WARMUP] = elapsed;
            }

            // 다음 반복을 위해 원상 복구 (측정 제외)
            em.clear();
            mafiaRoomService.leaveRoom(roomId, joinerId);
            em.flush();
        }

        Arrays.sort(nanos);
        double avg = Arrays.stream(nanos).average().orElse(0) / 1_000_000.0;
        double p50 = nanos[ITERATIONS / 2] / 1_000_000.0;
        double p95 = nanos[(int) (ITERATIONS * 0.95)] / 1_000_000.0;

        System.out.println();
        System.out.printf("==== 입장 1회 처리 시간 (%d인 방, 로컬 MariaDB, %d회) ====%n", ROOM_SIZE_AFTER_JOIN, ITERATIONS);
        System.out.println("클라이언트 재조회        : " + (clientsRefetch ? "있음 (12명 × 2요청)" : "없음 (목록 방송)"));
        System.out.printf("평균                    : %.2f ms%n", avg);
        System.out.printf("중앙값 (p50)            : %.2f ms%n", p50);
        System.out.printf("p95                     : %.2f ms%n", p95);
        System.out.println();
    }

    private Users newUser(String name) {
        Users user = Users.builder().loginId(name).password("pw").nickname(name).build();
        user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.OFFLINE).build());
        em.persist(user);
        return user;
    }
}
