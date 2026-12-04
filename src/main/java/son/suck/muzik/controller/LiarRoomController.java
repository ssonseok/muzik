package son.suck.muzik.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import son.suck.muzik.dto.LiarCreateRoomRequest;
import son.suck.muzik.dto.LiarParticipantResponse;
import son.suck.muzik.dto.LiarRoomResponse;
import son.suck.muzik.service.LiarRoomService;

import java.util.List;

@RestController
@RequestMapping("/api/liar/rooms")
@RequiredArgsConstructor
public class LiarRoomController {

    private final LiarRoomService liarRoomService;

    @PostMapping
    public ResponseEntity<LiarRoomResponse> createRoom(@Valid @RequestBody LiarCreateRoomRequest request,
                                                       @AuthenticationPrincipal(expression = "userId") Long userId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(liarRoomService.createRoom(request, userId));
    }

    @GetMapping
    public ResponseEntity<List<LiarRoomResponse>> getRoomList() {
        return ResponseEntity.ok(liarRoomService.getRoomList());
    }

    @PostMapping("/{roomId}/join")
    public ResponseEntity<Void> joinRoom(@PathVariable Long roomId,
                                         @AuthenticationPrincipal(expression = "userId") Long userId) {
        liarRoomService.joinRoom(roomId, userId);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{roomId}/leave")
    public ResponseEntity<Void> leaveRoom(@PathVariable Long roomId,
                                          @AuthenticationPrincipal(expression = "userId") Long userId) {
        liarRoomService.leaveRoom(roomId, userId);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/categories")
    public ResponseEntity<List<String>> getCategories() {
        return ResponseEntity.ok(liarRoomService.getCategories());
    }

    @GetMapping("/{roomId}")
    public ResponseEntity<LiarRoomResponse> getRoom(@PathVariable Long roomId) {
        return ResponseEntity.ok(liarRoomService.getRoom(roomId));
    }

    @GetMapping("/{roomId}/participants")
    public ResponseEntity<List<LiarParticipantResponse>> getParticipants(@PathVariable Long roomId) {
        return ResponseEntity.ok(liarRoomService.getParticipants(roomId));
    }
}
