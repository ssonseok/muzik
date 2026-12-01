package son.suck.muzik.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import son.suck.muzik.domain.UserOnlineStatus;
import son.suck.muzik.domain.UserStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class PresenceServiceTest {

    private static final long USER = 7L;

    /** 테스트에서 시간을 직접 움직이는 시계 */
    static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-01T00:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private MutableClock clock;
    private PresenceService presence;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        presence = new PresenceService(clock, Duration.ofSeconds(5));
    }

    private UserStatus activity(UserOnlineStatus status) {
        UserStatus userStatus = mock(UserStatus.class);
        given(userStatus.getStatus()).willReturn(status);
        return userStatus;
    }

    @Test
    @DisplayName("한 번도 연결한 적 없으면 오프라인")
    void neverConnected() {
        assertThat(presence.isOnline(USER)).isFalse();
    }

    @Test
    @DisplayName("연결 중이면 온라인")
    void connectedIsOnline() {
        presence.connected(USER, "s1");

        assertThat(presence.isOnline(USER)).isTrue();
    }

    @Test
    @DisplayName("페이지 이동: 옛 소켓이 먼저 끊기고 새 소켓이 1초 뒤 연결돼도 계속 온라인")
    void pageNavigationOldClosesFirst() {
        presence.connected(USER, "lobby");

        presence.disconnected("lobby");
        clock.advance(Duration.ofSeconds(1));
        assertThat(presence.isOnline(USER)).isTrue(); // 유예 시간 안

        presence.connected(USER, "game");
        clock.advance(Duration.ofMinutes(10));
        assertThat(presence.isOnline(USER)).isTrue();
    }

    @Test
    @DisplayName("페이지 이동: 새 소켓 연결 후 옛 소켓 끊김이 늦게 와도 온라인 (기존엔 OFFLINE 으로 덮어씀)")
    void pageNavigationNewConnectsFirst() {
        presence.connected(USER, "lobby");
        presence.connected(USER, "game");

        presence.disconnected("lobby"); // 늦게 도착한 끊김 이벤트

        clock.advance(Duration.ofMinutes(10));
        assertThat(presence.isOnline(USER)).isTrue();
    }

    @Test
    @DisplayName("다중 탭: 탭 하나만 닫으면 온라인 유지, 모두 닫고 유예 시간이 지나면 오프라인")
    void multipleTabs() {
        presence.connected(USER, "tab1");
        presence.connected(USER, "tab2");

        presence.disconnected("tab1");
        clock.advance(Duration.ofMinutes(1));
        assertThat(presence.isOnline(USER)).isTrue();

        presence.disconnected("tab2");
        clock.advance(Duration.ofSeconds(6));
        assertThat(presence.isOnline(USER)).isFalse();
    }

    @Test
    @DisplayName("브라우저 종료: 유예 시간(5초) 이내는 온라인, 지나면 오프라인")
    void graceBoundary() {
        presence.connected(USER, "s1");
        presence.disconnected("s1");

        clock.advance(Duration.ofMillis(4_999));
        assertThat(presence.isOnline(USER)).isTrue();

        clock.advance(Duration.ofMillis(1));
        assertThat(presence.isOnline(USER)).isFalse();
    }

    @Test
    @DisplayName("같은 세션의 끊김 이벤트가 중복으로 와도 다른 탭에 영향 없음 (멱등)")
    void duplicateDisconnectIsIdempotent() {
        presence.connected(USER, "tab1");
        presence.connected(USER, "tab2");

        presence.disconnected("tab1");
        presence.disconnected("tab1");
        presence.disconnected("unknown-session");

        clock.advance(Duration.ofMinutes(1));
        assertThat(presence.isOnline(USER)).isTrue();
    }

    @Test
    @DisplayName("오프라인 후 재접속하면 다시 온라인")
    void reconnectAfterOffline() {
        presence.connected(USER, "s1");
        presence.disconnected("s1");
        clock.advance(Duration.ofMinutes(1));
        assertThat(presence.isOnline(USER)).isFalse();

        presence.connected(USER, "s2");
        assertThat(presence.isOnline(USER)).isTrue();
    }

    @Test
    @DisplayName("표시 상태: 접속 중이 아니면 DB에 PLAYING 이 남아 있어도 OFFLINE (재배포 후 유령 상태 무시)")
    void offlineIgnoresStaleDbStatus() {
        assertThat(presence.resolveStatus(USER, activity(UserOnlineStatus.PLAYING)))
                .isEqualTo(UserOnlineStatus.OFFLINE);
        assertThat(presence.resolveStatus(USER, activity(UserOnlineStatus.ONLINE)))
                .isEqualTo(UserOnlineStatus.OFFLINE);
    }

    @Test
    @DisplayName("표시 상태: 접속 중이면 방 입장/게임 중은 유지, 그 외(OFFLINE 포함)는 ONLINE")
    void onlineUsesActivity() {
        presence.connected(USER, "s1");

        assertThat(presence.resolveStatus(USER, activity(UserOnlineStatus.IN_ROOM)))
                .isEqualTo(UserOnlineStatus.IN_ROOM);
        assertThat(presence.resolveStatus(USER, activity(UserOnlineStatus.PLAYING)))
                .isEqualTo(UserOnlineStatus.PLAYING);
        assertThat(presence.resolveStatus(USER, activity(UserOnlineStatus.OFFLINE)))
                .isEqualTo(UserOnlineStatus.ONLINE);
        assertThat(presence.resolveStatus(USER, null))
                .isEqualTo(UserOnlineStatus.ONLINE);
    }

    @Test
    @DisplayName("동시성: 여러 스레드가 같은 사용자의 세션 100개를 동시에 연결/해제해도 정확히 집계")
    void concurrentConnectDisconnect() throws Exception {
        int sessionCount = 100;
        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < sessionCount; i++) {
            String sessionId = "s" + i;
            futures.add(pool.submit(() -> {
                start.await();
                presence.connected(USER, sessionId);
                presence.disconnected(sessionId);
                return null;
            }));
        }
        presence.connected(USER, "survivor"); // 끝까지 열려 있는 세션 1개

        start.countDown();
        for (var f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        clock.advance(Duration.ofMinutes(1));
        assertThat(presence.isOnline(USER)).isTrue();

        presence.disconnected("survivor");
        clock.advance(Duration.ofSeconds(6));
        assertThat(presence.isOnline(USER)).isFalse();
    }
}
