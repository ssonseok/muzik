package son.suck.muzik.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import son.suck.muzik.domain.LiarMode;

@Getter
@Setter
@NoArgsConstructor
public class LiarCreateRoomRequest {

    @NotBlank(message = "방 이름을 입력하세요.")
    private String roomName;

    private int maxPlayers;

    @NotNull(message = "모드를 선택하세요.")
    private LiarMode mode;

    /** 제시어 카테고리 (비우면 매 판 무작위) */
    private String category;
}
