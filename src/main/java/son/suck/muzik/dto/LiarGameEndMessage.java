package son.suck.muzik.dto;

import son.suck.muzik.domain.LiarMode;

/** 게임 종료 방송 (/sub/room/{id}/liar, type = GAME_END) - 이때 처음으로 라이어·스파이·제시어를 공개한다 */
public record LiarGameEndMessage(String type, String winner, String reason, LiarMode mode,
                                 String category, String word, String foolWord,
                                 String liarNickname, String spyNickname) {
}
