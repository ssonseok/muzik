package son.suck.muzik.dto;

import jakarta.validation.constraints.NotNull;

public record LiarVoteRequest(@NotNull(message = "지목할 사람을 선택하세요.") Long targetParticipantId) {
}
