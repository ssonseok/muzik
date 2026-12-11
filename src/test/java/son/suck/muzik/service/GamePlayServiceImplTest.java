package son.suck.muzik.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import son.suck.muzik.domain.GameParticipant;
import son.suck.muzik.domain.GameRoom;
import son.suck.muzik.domain.Music;
import son.suck.muzik.domain.RoomStatus;
import son.suck.muzik.dto.ChatMessageDto;
import son.suck.muzik.repository.*;
import son.suck.muzik.support.Fixtures;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 노래퀴즈 게임 진행이 클라이언트가 보낸 닉네임이 아닌 userId(JWT) 기준으로 동작하는지 검증
 * 방장 = userId 1, 참가자 = userId 2, 3 / userId 4 = 외부인
 */
class GamePlayServiceImplTest {

    private static final long ROOM = 10L;

    private MusicRepository musicRepository;
    private GamePlayServiceImpl service;
    private GameRoom room;
    private GameParticipant host;
    private GameParticipant guest;

    @BeforeEach
    void setUp() {
        GameRoomRepository gameRoomRepository = mock(GameRoomRepository.class);
        musicRepository = mock(MusicRepository.class);
        service = new GamePlayServiceImpl(
                gameRoomRepository,
                mock(GameParticipantRepository.class),
                mock(UsersRepository.class),
                musicRepository,
                mock(MuzikRecordService.class),
                mock(org.springframework.context.ApplicationEventPublisher.class)
        );

        room = Fixtures.muzikRoom(ROOM);
        host = Fixtures.join(room, Fixtures.user(1L, "host"), true);
        guest = Fixtures.join(room, Fixtures.user(2L, "guest"), false);
        Fixtures.join(room, Fixtures.user(3L, "guest2"), false);

        given(gameRoomRepository.findById(ROOM)).willReturn(Optional.of(room));
        given(musicRepository.findRandomQuizSet(anyString(), anyInt(), anyInt(), anyInt()))
                .willReturn(List.of(
                        Music.builder().title("Hype Boy").artist("NewJeans").genre("KPOP").releaseYear(2022).youtubeId("a").build(),
                        Music.builder().title("Ditto").artist("NewJeans").genre("KPOP").releaseYear(2022).youtubeId("b").build()
                ));
    }

    private ChatMessageDto message(String type, long senderId, String sender, String text) {
        ChatMessageDto message = new ChatMessageDto();
        message.setRoomId(ROOM);
        message.setType(type);
        message.setSenderId(senderId);
        message.setSender(sender);
        message.setMessage(text);
        return message;
    }

    @Test
    @DisplayName("방장이 아니면 게임을 시작할 수 없다")
    void onlyHostCanStart() {
        ChatMessageDto result = service.processStart(message("START", 2L, "guest", "시작"));

        assertThat(result.getType()).isEqualTo("TALK");
        assertThat(result.getMessage()).contains("방장만");
        assertThat(room.getRoomStatus()).isEqualTo(RoomStatus.WAITING);
        verify(musicRepository, never()).findRandomQuizSet(anyString(), anyInt(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("닉네임을 방장으로 위조해도 senderId 기준으로 판단한다")
    void spoofedHostNicknameCannotStart() {
        ChatMessageDto result = service.processStart(message("START", 2L, "host", "시작"));

        assertThat(result.getType()).isEqualTo("TALK");
        assertThat(room.getRoomStatus()).isEqualTo(RoomStatus.WAITING);
    }

    @Test
    @DisplayName("방장은 시작 가능, 진행 중에 다시 시작은 불가")
    void hostStartsOnce() {
        assertThat(service.processStart(message("START", 1L, "host", "시작")).getType()).isEqualTo("START");
        assertThat(room.getRoomStatus()).isEqualTo(RoomStatus.PLAYING);

        ChatMessageDto again = service.processStart(message("START", 1L, "host", "시작"));
        assertThat(again.getType()).isEqualTo("TALK");
        assertThat(again.getMessage()).contains("이미 게임이 진행 중");
    }

    @Test
    @DisplayName("정답 점수는 닉네임이 아닌 senderId 주인에게 들어간다")
    void scoreGoesToSenderId() {
        service.processStart(message("START", 1L, "host", "시작"));

        // guest(2)가 sender 를 "host" 로 위조해서 정답 제출
        ChatMessageDto result = service.checkAnswer(message("TALK", 2L, "host", "hype boy"));

        assertThat(result.getType()).isEqualTo("ANSWER_AND_NEXT");
        assertThat(guest.getCurrentScore()).isEqualTo(10);
        assertThat(host.getCurrentScore()).isZero();
    }

    @Test
    @DisplayName("스킵 투표는 userId 기준으로 1인 1표")
    void skipVoteIsPerUserId() {
        service.processStart(message("START", 1L, "host", "시작"));

        service.processSkip(message("SKIP", 2L, "guest", "스킵"));
        // 같은 userId 가 닉네임만 바꿔서 다시 투표
        ChatMessageDto second = service.processSkip(message("SKIP", 2L, "다른닉네임", "스킵"));

        assertThat(second.getType()).isEqualTo("TALK");
        assertThat(second.getMessage()).contains("이미 스킵에 투표");
    }

    @Test
    @DisplayName("방 참가자가 아니면 입장 메시지를 보낼 수 없다")
    void outsiderCannotEnter() {
        assertThatThrownBy(() -> service.processEnter(message("ENTER", 4L, "outsider", "")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("입장 메시지의 닉네임은 DB 값으로 채워진다")
    void enterUsesDbNickname() {
        ChatMessageDto result = service.processEnter(message("ENTER", 2L, "가짜닉네임", ""));

        assertThat(result.getSender()).isEqualTo("guest");
    }

    @Test
    @DisplayName("방 삭제로 closeGame 하면 메모리의 진행 중 게임이 사라짐 (기존: 게임 도중 모두 나가면 계속 남음)")
    void closeGameRemovesSession() {
        service.processStart(message("START", 1L, "host", "시작"));
        assertThat(service.activeGameCount()).isEqualTo(1);

        service.closeGame(ROOM);

        assertThat(service.activeGameCount()).isZero();
        assertThat(service.processSkip(message("SKIP", 2L, "guest", "")).getMessage())
                .contains("진행 중인 게임이 없습니다");
    }
}
