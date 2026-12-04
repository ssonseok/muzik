package son.suck.muzik.dto;

import jakarta.validation.constraints.NotBlank;

public record LiarGuessRequest(@NotBlank(message = "제시어를 입력하세요.") String word) {
}
