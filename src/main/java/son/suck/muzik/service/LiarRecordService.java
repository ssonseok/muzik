package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.*;
import son.suck.muzik.repository.*;
import son.suck.muzik.session.LiarGameState;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 끝난 라이어 게임 기록 (공통 game_record·game_record_player + 라이어 상세) + 누적 통계 갱신.
 * 게임 종료와 같은 트랜잭션에서 호출된다 (엔진의 endGame 은 한 판에 한 번만 실행).
 *
 * 규칙 (마피아와 같은 원칙)
 * - 승리 팀이면 WIN. 투표로 제거된 스파이도 라이어 편이 이기면 WIN
 * - 게임 도중 나간 사람은 팀이 이겨도 LOSE
 */
@Service
@RequiredArgsConstructor
public class LiarRecordService {

    private final GameRecordRepository gameRecordRepository;
    private final LiarRecordDetailRepository detailRepository;
    private final LiarPlayerResultRepository playerResultRepository;
    private final UserGameStatsRepository userGameStatsRepository;
    private final LiarRoleStatsRepository roleStatsRepository;
    private final UsersRepository usersRepository;

    @Transactional
    public GameRecord recordGameEnd(LiarGameState state, LiarEndReason endReason) {
        LiarTeam winner = endReason.winner();
        Map<Long, LiarRole> roles = state.getRoles();

        GameRecord record = GameRecord.builder()
                .gameType(RoomType.liar)
                .roomId(state.getRoomId())
                .playerCount(roles.size())
                .endedAt(LocalDateTime.now())
                .build();

        List<Long> participantIds = new ArrayList<>(roles.keySet());
        List<GameRecordPlayer> rows = participantIds.stream()
                .map(p -> record.addPlayer(usersRepository.getReferenceById(state.userOf(p)),
                        resultOf(roles.get(p), winner, state.getLeft().contains(p))))
                .toList();
        gameRecordRepository.save(record);

        for (int i = 0; i < participantIds.size(); i++) {
            Long participantId = participantIds.get(i);
            LiarRole role = roles.get(participantId);
            boolean left = state.getLeft().contains(participantId);
            playerResultRepository.save(LiarPlayerResult.builder()
                    .recordPlayer(rows.get(i))
                    .role(role)
                    .eliminated(state.getEliminated().contains(participantId))
                    .leftGame(left)
                    .build());

            int win = rows.get(i).getResult() == GameResult.WIN ? 1 : 0;
            Long userId = state.userOf(participantId);
            userGameStatsRepository.increment(userId, RoomType.liar.name(), win, left ? 1 : 0);
            roleStatsRepository.increment(userId, state.getMode().name(), role.name(), win);
        }

        detailRepository.save(LiarRecordDetail.builder()
                .record(record)
                .mode(state.getMode())
                .category(state.getCategory())
                .word(state.getWord())
                .foolWord(state.getFoolWord())
                .endReason(endReason)
                .rounds(state.getRound())
                .build());
        return record;
    }

    static GameResult resultOf(LiarRole role, LiarTeam winner, boolean left) {
        if (left) {
            return GameResult.LOSE;
        }
        return LiarTeam.of(role) == winner ? GameResult.WIN : GameResult.LOSE;
    }
}
