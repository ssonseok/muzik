package son.suck.muzik.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RoomTypeTest {

    @Test
    @DisplayName("마피아 방 정원은 4~12명만 허용 (기존엔 화면 select 로만 제한)")
    void mafiaCapacity() {
        assertThatCode(() -> mafiaRoom(4)).doesNotThrowAnyException();
        assertThatCode(() -> mafiaRoom(12)).doesNotThrowAnyException();
        assertThatThrownBy(() -> mafiaRoom(3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> mafiaRoom(100)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("노래 퀴즈 방 정원은 최대 8명")
    void muzikCapacity() {
        assertThatCode(() -> muzikRoom(8)).doesNotThrowAnyException();
        assertThatThrownBy(() -> muzikRoom(9)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> muzikRoom(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("마피아는 4명 미만이면 시작 불가")
    void mafiaStartPlayers() {
        assertThatThrownBy(() -> RoomType.mafia.validateStartPlayers(3))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("최소 4명");
        assertThatCode(() -> RoomType.mafia.validateStartPlayers(4)).doesNotThrowAnyException();
    }

    private static GameRoom mafiaRoom(int capacity) {
        return GameRoom.miniGameRoomBuilder()
                .roomName("r").maxPlayers(capacity).roomStatus("WAITING").roomType(RoomType.mafia).build();
    }

    private static GameRoom muzikRoom(int capacity) {
        return GameRoom.builder()
                .roomName("r").maxPlayers(capacity).roomStatus("WAITING")
                .genre("KPOP").startYear(2000).endYear(2024).musicCount(5).build();
    }
}
