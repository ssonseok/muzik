package son.suck.muzik.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import son.suck.muzik.dto.LiarGameView;
import son.suck.muzik.dto.LiarGuessRequest;
import son.suck.muzik.dto.LiarVoteRequest;
import son.suck.muzik.service.LiarGameService;

/** 라이어 게임 행동 (시작·투표·추측) + 내 시점의 현재 상태. 단계 진행은 서버 타이머만 한다 */
@RestController
@RequestMapping("/api/liar/rooms/{roomId}")
@RequiredArgsConstructor
public class LiarPlayController {

    private final LiarGameService liarGameService;

    @PostMapping("/start")
    public ResponseEntity<Void> start(@PathVariable Long roomId,
                                      @AuthenticationPrincipal(expression = "userId") Long userId) {
        liarGameService.start(roomId, userId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/vote")
    public ResponseEntity<Void> vote(@PathVariable Long roomId, @Valid @RequestBody LiarVoteRequest request,
                                     @AuthenticationPrincipal(expression = "userId") Long userId) {
        liarGameService.vote(roomId, userId, request.targetParticipantId());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/guess")
    public ResponseEntity<Void> guess(@PathVariable Long roomId, @Valid @RequestBody LiarGuessRequest request,
                                      @AuthenticationPrincipal(expression = "userId") Long userId) {
        liarGameService.guess(roomId, userId, request.word());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/game")
    public ResponseEntity<LiarGameView> view(@PathVariable Long roomId,
                                             @AuthenticationPrincipal(expression = "userId") Long userId) {
        return ResponseEntity.ok(liarGameService.view(roomId, userId));
    }
}
