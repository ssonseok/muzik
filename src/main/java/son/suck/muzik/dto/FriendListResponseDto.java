package son.suck.muzik.dto;

import lombok.Getter;
import son.suck.muzik.domain.UserOnlineStatus;
import son.suck.muzik.domain.Users;

@Getter
public class FriendListResponseDto {
    private Long friendshipId;
    private Long friendUserId;
    private String friendNickname;
    private UserOnlineStatus status;

    /**
     * @param status 접속 여부(PresenceService) + 활동 상태(DB)를 합쳐 계산한 최종 상태
     */
    public FriendListResponseDto(Long friendshipId, Users friendUser, UserOnlineStatus status) {
        this.friendshipId = friendshipId;
        this.friendUserId = friendUser.getId();
        this.friendNickname = friendUser.getNickname();
        this.status = status;
    }
}
