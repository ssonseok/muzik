package son.suck.muzik.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class CreateRoomRequest {
    // 방장 ID는 요청 바디가 아닌 JWT 토큰에서 가져옴
    private String roomName;
    private int maxPlayers;
    private String password;
    private String genre;
    private int musicCount;
    private int startYear;
    private int endYear;
}
