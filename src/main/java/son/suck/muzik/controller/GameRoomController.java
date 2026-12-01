package son.suck.muzik.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import son.suck.muzik.dto.CreateRoomRequest;
import son.suck.muzik.dto.GameRoomDetailResponse;
import son.suck.muzik.dto.GameRoomResponse;
import son.suck.muzik.service.GameRoomService;

import java.util.List;

/**
 * 노래퀴즈 방 API. 생성/입장/퇴장 후 로비 목록 방송은 MuzikRoomEventListener 가 담당한다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms")
public class GameRoomController {

    private final GameRoomService gameRoomService;

    /**
     * 1. 게임방 생성 API (방장 = 토큰의 사용자)
     * POST /api/rooms
     */
    @PostMapping
    public ResponseEntity<GameRoomResponse> createRoom(
            @RequestBody CreateRoomRequest request,
            @AuthenticationPrincipal(expression = "userId") Long userId) {
        return ResponseEntity.ok(gameRoomService.createRoom(request, userId));
    }

    /**
     * 2. 대기실 게임방 목록 조회 API (최초 진입용, 이후는 /topic/lobby 실시간 갱신)
     * GET /api/rooms
     */
    @GetMapping
    public ResponseEntity<List<GameRoomResponse>> getWaitingRooms() {
        return ResponseEntity.ok(gameRoomService.getWaitingRooms());
    }

    /**
     * 3. 게임방 입장 API
     * POST /api/rooms/{roomId}/enter
     */
    @PostMapping("/{roomId}/enter")
    public ResponseEntity<String> enterRoom(
            @PathVariable("roomId") Long roomId,
            @AuthenticationPrincipal(expression = "userId") Long userId) {
        gameRoomService.enterRoom(roomId, userId);
        return ResponseEntity.ok("방 입장에 성공했습니다. (실시간 로비 갱신 완료)");
    }

    /**
     * 4. 방 상세 정보 및 참여자 목록 조회 API
     * GET /api/rooms/{roomId}
     */
    @GetMapping("/{roomId}")
    public ResponseEntity<GameRoomDetailResponse> getRoomDetail(@PathVariable("roomId") Long roomId) {
        return ResponseEntity.ok(gameRoomService.getRoomDetail(roomId));
    }

    /**
     * 5. 게임방 퇴장 API
     * POST /api/rooms/{roomId}/leave
     */
    @PostMapping("/{roomId}/leave")
    public ResponseEntity<String> leaveRoom(
            @PathVariable("roomId") Long roomId,
            @AuthenticationPrincipal(expression = "userId") Long userId) {
        gameRoomService.leaveRoom(roomId, userId);
        return ResponseEntity.ok("방에서 퇴장했습니다.");
    }
}
