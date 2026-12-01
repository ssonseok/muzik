package son.suck.muzik.domain;

/**
 * 게임 종류 + 게임별 인원 규칙
 *
 * 상수 이름이 DB(game_room.room_type)에 그대로(소문자) 저장되므로 이름은 바꾸지 말 것.
 * - minPlayers: 게임을 시작할 수 있는 최소 인원
 * - maxPlayers: 방 정원으로 설정할 수 있는 최대 인원
 * 새 게임은 상수 한 줄 추가로 인원 규칙이 정해진다.
 */
public enum RoomType {
    muzik(1, 8),
    mafia(4, 12),
    liar(3, 8); // 서버 구현 전 (현재 liarGame.html 은 로그인 없는 미니 페이지)

    private final int minPlayers;
    private final int maxPlayers;

    RoomType(int minPlayers, int maxPlayers) {
        this.minPlayers = minPlayers;
        this.maxPlayers = maxPlayers;
    }

    public int getMinPlayers() {
        return minPlayers;
    }

    public int getMaxPlayers() {
        return maxPlayers;
    }

    /** 방을 만들 때 정한 정원이 이 게임에서 허용되는 범위인지 */
    public void validateCapacity(int capacity) {
        if (capacity < minPlayers || capacity > maxPlayers) {
            throw new IllegalArgumentException(
                    "방 정원은 " + minPlayers + "~" + maxPlayers + "명 사이여야 합니다.");
        }
    }

    /** 현재 인원으로 게임을 시작할 수 있는지 (정원은 방 생성 시 검증되므로 최소 인원만 확인) */
    public void validateStartPlayers(int players) {
        if (players < minPlayers) {
            throw new IllegalStateException(
                    "게임을 시작하려면 최소 " + minPlayers + "명의 인원이 필요합니다.");
        }
    }
}
