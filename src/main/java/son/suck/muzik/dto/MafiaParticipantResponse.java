package son.suck.muzik.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class MafiaParticipantResponse {

    private Long participantId;
    private String nickname;
    private boolean alive;
    private boolean host;
    private boolean left;   // 게임 도중 나감(탈주) - 게임이 끝나면 목록에서 정리됨
}
