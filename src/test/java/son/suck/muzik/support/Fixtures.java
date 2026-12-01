package son.suck.muzik.support;

import org.springframework.test.util.ReflectionTestUtils;
import son.suck.muzik.domain.GameParticipant;
import son.suck.muzik.domain.GameRoom;
import son.suck.muzik.domain.Mafia_Role;
import son.suck.muzik.domain.Users;

/**
 * DB 없이 엔티티를 만들기 위한 테스트 픽스처 (id는 리플렉션으로 주입)
 */
public final class Fixtures {

    private Fixtures() {
    }

    public static Users user(long id, String nickname) {
        Users user = Users.builder()
                .loginId("login" + id)
                .password("pw")
                .nickname(nickname)
                .build();
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    public static GameRoom muzikRoom(long id) {
        GameRoom room = GameRoom.builder()
                .roomName("room")
                .maxPlayers(8)
                .roomStatus("WAITING")
                .genre("KPOP")
                .startYear(2000)
                .endYear(2024)
                .musicCount(2)
                .build();
        ReflectionTestUtils.setField(room, "id", id);
        return room;
    }

    /** 참가자를 만들고 방의 참가자 목록에도 추가 */
    public static GameParticipant join(GameRoom room, Users user, boolean host) {
        GameParticipant participant = GameParticipant.builder()
                .user(user)
                .gameRoom(room)
                .isHost(host)
                .build();
        ReflectionTestUtils.setField(participant, "id", user.getId() * 100);
        room.getParticipants().add(participant);
        return participant;
    }

    public static GameParticipant join(GameRoom room, Users user, Mafia_Role role) {
        GameParticipant participant = join(room, user, false);
        participant.assignRole(role);
        return participant;
    }
}
