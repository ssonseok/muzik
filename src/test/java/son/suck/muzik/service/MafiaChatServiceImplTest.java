package son.suck.muzik.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import son.suck.muzik.domain.GameParticipant;
import son.suck.muzik.domain.GameRoom;
import son.suck.muzik.domain.Mafia_Role;
import son.suck.muzik.dto.MafiaChatMessageDto;
import son.suck.muzik.repository.GameParticipantRepository;
import son.suck.muzik.support.Fixtures;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 마피아 채팅이 "보내는 순간의 마피아"에게만 전달되는지 검증
 * (다시하기로 역할이 바뀐 이전 마피아에게 새 판 마피아 채팅이 새던 버그의 회귀 방지)
 */
class MafiaChatServiceImplTest {

    private static final long ROOM = 1L;

    private GameParticipantRepository repository;
    private SimpMessagingTemplate messagingTemplate;
    private MafiaChatServiceImpl service;

    private GameParticipant currentMafia;     // userId 1: 이번 판 마피아 (발신자)
    private GameParticipant otherMafia;       // userId 2: 이번 판 마피아
    private GameParticipant formerMafia;      // userId 3: 지난 판 마피아 -> 이번 판 시민

    @BeforeEach
    void setUp() {
        repository = mock(GameParticipantRepository.class);
        messagingTemplate = mock(SimpMessagingTemplate.class);
        service = new MafiaChatServiceImpl(repository, messagingTemplate, mock(MafiaPlayService.class));

        GameRoom room = Fixtures.muzikRoom(ROOM);
        currentMafia = Fixtures.join(room, Fixtures.user(1L, "mafia1"), Mafia_Role.MAFIA);
        otherMafia = Fixtures.join(room, Fixtures.user(2L, "mafia2"), Mafia_Role.MAFIA);
        formerMafia = Fixtures.join(room, Fixtures.user(3L, "former"), Mafia_Role.CITIZEN);

        given(repository.findByGameRoomIdWithUser(ROOM)).willReturn(room.getParticipants());
        given(repository.findByGameRoomIdAndUserId(ROOM, 1L)).willReturn(Optional.of(currentMafia));
        given(repository.findByGameRoomIdAndUserId(ROOM, 3L)).willReturn(Optional.of(formerMafia));
    }

    @Test
    @DisplayName("마피아 채팅은 현재 마피아에게만 개인 전송된다")
    void mafiaChatGoesOnlyToCurrentMafia() {
        MafiaChatMessageDto message = new MafiaChatMessageDto(null, null, null, "오늘 밤 민수");

        service.sendMafiaChat(ROOM, 1L, message);

        verify(messagingTemplate).convertAndSendToUser(eq("1"), eq("/queue/mafia-chat"), any(Object.class));
        verify(messagingTemplate).convertAndSendToUser(eq("2"), eq("/queue/mafia-chat"), any(Object.class));
        verify(messagingTemplate, never()).convertAndSendToUser(eq("3"), anyString(), any(Object.class));
    }

    @Test
    @DisplayName("방 전체 채널로는 마피아 채팅을 방송하지 않는다")
    void mafiaChatIsNotBroadcastToRoom() {
        service.sendMafiaChat(ROOM, 1L, new MafiaChatMessageDto(null, null, null, "hi"));

        verify(messagingTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    @DisplayName("마피아가 아닌 사람(이전 마피아 포함)은 마피아 채팅을 보낼 수 없다")
    void nonMafiaCannotSend() {
        assertThatThrownBy(() ->
                service.sendMafiaChat(ROOM, 3L, new MafiaChatMessageDto(null, null, null, "hi")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("보낸 사람 정보는 클라이언트 값이 아닌 서버가 채운다")
    void senderIsFilledByServer() {
        MafiaChatMessageDto spoofed = new MafiaChatMessageDto(ROOM, 999L, "가짜닉네임", "hi");

        service.sendMafiaChat(ROOM, 1L, spoofed);

        org.assertj.core.api.Assertions.assertThat(spoofed.getSenderId()).isEqualTo(1L);
        org.assertj.core.api.Assertions.assertThat(spoofed.getSenderName()).isEqualTo("mafia1");
    }
}
