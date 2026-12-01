package son.suck.muzik.service;

import org.springframework.stereotype.Service;
import son.suck.muzik.domain.UserOnlineStatus;
import son.suck.muzik.domain.UserStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 실시간 접속 여부(Presence) 관리 - 서버 메모리 기반
 *
 * [기존 문제]
 * 접속 여부를 DB 컬럼 하나(UserStatus.status)에 저장하고, 웹소켓 연결/해제·로그인·방 입장 등
 * 여러 이벤트가 순서 보장 없이 덮어써서 페이지 이동만 해도 OFFLINE 으로 바뀌거나,
 * 탭 하나만 닫아도 OFFLINE 이 되는 문제가 있었다.
 *
 * [해결]
 * 1) 사용자별 "열려 있는 웹소켓 세션 목록"을 관리 -> 세션이 1개 이상이면 온라인 (다중 탭 대응)
 * 2) 마지막 세션이 끊겨도 GRACE(5초) 동안은 온라인으로 간주 -> 페이지 이동 중 깜빡임 방지
 *    (타이머 대신 "마지막으로 끊긴 시각"을 기록해두고 조회 시 계산 -> 예약 작업 간 경합이 없음)
 * 3) DB의 UserStatus 는 "활동 상태"(방 입장/게임 중)만 담당하고,
 *    최종 표시 상태 = 접속 여부(여기) + 활동 상태(DB) 로 합쳐서 계산한다.
 *
 * 동시성: 사용자 단위 갱신은 ConcurrentHashMap.compute 안에서만 수행 (키 단위 잠금)
 * 한계: 단일 서버 메모리 기준 (서버 재시작 시 초기화되며, 그 자체로 "전원 오프라인"이 되어 유령 접속자가 생기지 않음)
 */
@Service
public class PresenceService {

    static final Duration DEFAULT_GRACE = Duration.ofSeconds(5);

    private final Clock clock;
    private final Duration grace;

    /** userId -> 접속 정보 */
    private final ConcurrentHashMap<Long, Presence> users = new ConcurrentHashMap<>();
    /** 웹소켓 sessionId -> userId (끊김 이벤트에는 sessionId만 확실히 오므로 역방향 조회용) */
    private final ConcurrentHashMap<String, Long> sessions = new ConcurrentHashMap<>();

    public PresenceService() {
        this(Clock.systemUTC(), DEFAULT_GRACE);
    }

    PresenceService(Clock clock, Duration grace) {
        this.clock = clock;
        this.grace = grace;
    }

    /** 웹소켓 연결 (같은 사용자가 여러 탭/페이지로 여러 개 연결할 수 있음) */
    public void connected(Long userId, String sessionId) {
        if (userId == null || sessionId == null) {
            return;
        }
        sessions.put(sessionId, userId);
        users.compute(userId, (id, presence) -> {
            Presence p = (presence == null) ? new Presence() : presence;
            p.sessionIds.add(sessionId);
            return p;
        });
    }

    /**
     * 웹소켓 연결 종료.
     * Spring 은 같은 세션의 끊김 이벤트를 두 번 이상 보낼 수 있으므로 멱등하게 처리한다.
     */
    public void disconnected(String sessionId) {
        if (sessionId == null) {
            return;
        }
        Long userId = sessions.remove(sessionId);
        if (userId == null) {
            return; // 이미 처리된 세션
        }
        users.computeIfPresent(userId, (id, p) -> {
            p.sessionIds.remove(sessionId);
            if (p.sessionIds.isEmpty()) {
                p.lastDisconnectedAt = clock.instant();
            }
            return p;
        });
    }

    /** 현재 접속 중인지 (열린 세션이 있거나, 마지막 세션이 끊긴 지 GRACE 이내) */
    public boolean isOnline(Long userId) {
        if (userId == null) {
            return false;
        }
        boolean[] online = {false};
        users.computeIfPresent(userId, (id, p) -> {
            if (!p.sessionIds.isEmpty()) {
                online[0] = true;
                return p;
            }
            if (p.lastDisconnectedAt != null
                    && clock.instant().isBefore(p.lastDisconnectedAt.plus(grace))) {
                online[0] = true;
                return p;
            }
            return null; // 유예 시간이 지난 오프라인 사용자는 정리
        });
        return online[0];
    }

    /**
     * 화면에 보여줄 최종 상태 = 접속 여부 + 활동 상태(DB)
     * - 접속 중이 아니면 DB 값과 무관하게 OFFLINE (재배포 후 DB에 남은 ONLINE/PLAYING 유령 상태 무시)
     * - 접속 중이면 방 입장/게임 중은 그대로, 그 외는 ONLINE
     */
    public UserOnlineStatus resolveStatus(Long userId, UserStatus activity) {
        if (!isOnline(userId)) {
            return UserOnlineStatus.OFFLINE;
        }
        if (activity != null
                && (activity.getStatus() == UserOnlineStatus.IN_ROOM
                || activity.getStatus() == UserOnlineStatus.PLAYING)) {
            return activity.getStatus();
        }
        return UserOnlineStatus.ONLINE;
    }

    private static final class Presence {
        private final Set<String> sessionIds = new HashSet<>();
        private Instant lastDisconnectedAt;
    }
}
