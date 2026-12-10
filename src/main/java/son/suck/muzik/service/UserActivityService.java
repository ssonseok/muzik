package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.UserStatus;
import son.suck.muzik.repository.UserStatusRepository;

import java.util.Collection;
import java.util.List;

/**
 * 활동 상태(DB의 UserStatus: 방 입장/게임 중) 갱신 전용 서비스.
 * 접속 여부(온라인/오프라인)는 PresenceService 가 담당하며, 친구 목록에는 둘을 합쳐 표시한다.
 *
 * 별도 빈으로 분리한 이유: 마피아 게임 종료 처리는 스케줄러 스레드에서 트랜잭션 없이 호출될 수 있어,
 * 엔티티의 지연 로딩(user.getUserStatus()) 대신 이 서비스의 트랜잭션 안에서 조회·변경한다.
 */
@Service
@RequiredArgsConstructor
public class UserActivityService {

    private final UserStatusRepository userStatusRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void enterRoom(Long userId, Long roomId) {
        userStatusRepository.findByUserId(userId)
                .ifPresent(status -> status.updateInRoom(roomId));
        publishChanged(List.of(userId));
    }

    @Transactional
    public void leaveRoom(Long userId) {
        userStatusRepository.findByUserId(userId)
                .ifPresent(UserStatus::updateOnline);
        publishChanged(List.of(userId));
    }

    @Transactional
    public void startPlaying(Collection<Long> userIds) {
        userIds.forEach(userId -> userStatusRepository.findByUserId(userId)
                .ifPresent(UserStatus::updatePlaying));
        publishChanged(userIds);
    }

    @Transactional
    public void backToRoom(Collection<Long> userIds, Long roomId) {
        userIds.forEach(userId -> userStatusRepository.findByUserId(userId)
                .ifPresent(status -> status.updateInRoom(roomId)));
        publishChanged(userIds);
    }

    private void publishChanged(Collection<Long> userIds) {
        eventPublisher.publishEvent(new UserActivityChangedEvent(List.copyOf(userIds)));
    }
}
