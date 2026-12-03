package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.*;
import son.suck.muzik.repository.GameRecordRepository;
import son.suck.muzik.repository.MafiaPlayerResultRepository;
import son.suck.muzik.repository.MafiaRoleStatsRepository;
import son.suck.muzik.repository.UserGameStatsRepository;
import son.suck.muzik.repository.MafiaRecordDetailRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 끝난 마피아 게임을 기록한다 (공통 game_record·game_record_player + 마피아 상세) + 누적 통계 갱신.
 * 게임 종료 판정과 같은 트랜잭션에서 호출되어, 종료 상태와 기록이 함께 커밋되거나 함께 롤백된다.
 */
@Service
@RequiredArgsConstructor
public class MafiaRecordService {

    private final GameRecordRepository gameRecordRepository;
    private final MafiaRecordDetailRepository detailRepository;
    private final MafiaPlayerResultRepository playerResultRepository;
    private final UserGameStatsRepository userGameStatsRepository;
    private final MafiaRoleStatsRepository roleStatsRepository;

    /**
     * @param participants 종료 시점의 참가자 전원 (탈주자 포함)
     * @param deathCauses  참가자ID -> 사망 원인 (밤 살해·처형). 탈주는 참가자의 leftGame 으로 판단
     */
    @Transactional
    public GameRecord recordGameEnd(GameRoom room, List<GameParticipant> participants, MafiaTeam winnerTeam,
                                    Map<Long, MafiaDeathCause> deathCauses, int nightsPlayed) {

        GameRecord record = GameRecord.builder()
                .gameType(room.getRoomType())
                .roomId(room.getId())
                .playerCount(participants.size())
                .endedAt(LocalDateTime.now())
                .build();

        List<GameRecordPlayer> rows = participants.stream()
                .map(p -> record.addPlayer(p.getUser(), resultOf(p, winnerTeam)))
                .toList();
        gameRecordRepository.save(record);

        for (int i = 0; i < participants.size(); i++) {
            GameParticipant p = participants.get(i);
            playerResultRepository.save(MafiaPlayerResult.builder()
                    .recordPlayer(rows.get(i))
                    .role(p.getMafiaRole())
                    .survived(p.isAlive())
                    .leftGame(p.isLeftGame())
                    .deathCause(p.isLeftGame() ? MafiaDeathCause.LEFT : deathCauses.get(p.getId()))
                    .build());
        }

        // 누적 통계 반영 (같은 트랜잭션, DB 에서 원자적 증가)
        for (int i = 0; i < participants.size(); i++) {
            GameParticipant p = participants.get(i);
            Long userId = p.getUser().getId();
            int win = rows.get(i).getResult() == GameResult.WIN ? 1 : 0;
            userGameStatsRepository.increment(userId, room.getRoomType().name(), win, p.isLeftGame() ? 1 : 0);
            roleStatsRepository.increment(userId, p.getMafiaRole().name(), win, p.isAlive() ? 1 : 0);
        }

        detailRepository.save(MafiaRecordDetail.builder()
                .record(record)
                .winnerTeam(winnerTeam)
                .nightsPlayed(nightsPlayed)
                .mafiaCount((int) participants.stream().filter(p -> p.getMafiaRole() == Mafia_Role.MAFIA).count())
                .build());

        return record;
    }

    /** 승리 팀이면 WIN (죽었어도 팀이 이기면 승리). 단 탈주자는 팀이 이겨도 LOSE */
    static GameResult resultOf(GameParticipant participant, MafiaTeam winnerTeam) {
        if (participant.isLeftGame()) {
            return GameResult.LOSE;
        }
        return MafiaTeam.of(participant.getMafiaRole()) == winnerTeam ? GameResult.WIN : GameResult.LOSE;
    }
}
