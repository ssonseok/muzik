package son.suck.muzik.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.MafiaNightActionRequestDto;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/**
 * QA 시나리오: 게임 도중 참가자 이탈 (준비 과정은 MafiaGameTestSupport)
 */
class MafiaLeaveDuringGameTest extends MafiaGameTestSupport {

    @Test
    @DisplayName("[수정] 마피아가 지목한 대상이 밤 도중 나가도 밤 결과가 정상 정산되고(사망자 없음) 낮 단계로 넘어간다")
    void mafiaTargetLeavesDuringNight_gameContinues() {
        GameParticipant mafia = withRole(Mafia_Role.MAFIA);
        GameParticipant target = firstNonMafia();

        mafiaPlayService.processNightAction(mafia.getUser().getId(),
                nightAction(target.getId(), MafiaNightActionRequestDto.ActionType.MAFIA_KILL));

        mafiaRoomService.leaveRoom(roomId, target.getUser().getId());   // 지목된 사람이 [나가기]
        nextRequest();

        // 채팅창 안내
        verify(messagingTemplate).convertAndSend(eq("/sub/room/" + roomId + "/game"),
                eq(Map.of("type", "PLAYER_LEFT", "message", "💀 " + target.getUser().getNickname() + "님이 탈주하여 사망하였습니다.")));

        int scheduledBeforeNightEnd = scheduled.size();

        // 밤 30초 끝 -> 결과 계산: 예외 없이 정산
        assertThatCode(this::runLatestScheduled).doesNotThrowAnyException();

        // 낮 단계가 예약됨 = 게임 계속 진행 (기존: 예약되지 않아 멈춤)
        assertThat(scheduled).hasSize(scheduledBeforeNightEnd + 1);

        // 이탈자는 삭제가 아니라 탈주(=사망)로 남아 있다가 게임 종료 시 정리
        GameParticipant left = em.find(GameParticipant.class, target.getId());
        assertThat(left.isLeftGame()).isTrue();
        assertThat(left.isAlive()).isFalse();
        assertThat(em.find(UserStatus.class, target.getUser().getId()).getStatus()).isEqualTo(UserOnlineStatus.ONLINE);

        // 탈주자 외에는 아무도 죽지 않음 (이미 떠난 사람을 지목한 밤이므로)
        assertThat(participants()).filteredOn(p -> !p.isLeftGame()).allMatch(GameParticipant::isAlive);
    }

    @Test
    @DisplayName("[수정] 시민 2명이 나가 마피아 1 : 경찰 1 이 되면 단계가 끝나기를 기다리지 않고 즉시 마피아 승리")
    void citizensLeave_mafiaWinsImmediately() {
        List<GameParticipant> citizens = participants().stream()
                .filter(p -> p.getMafiaRole() == Mafia_Role.CITIZEN).toList();
        assertThat(citizens).as("4인 게임: 마피아1 경찰1 시민2").hasSize(2);

        mafiaRoomService.leaveRoom(roomId, citizens.get(0).getUser().getId());
        nextRequest();
        assertThat(em.find(GameRoom.class, roomId).getRoomStatus()).as("마피아1 : 시민팀2 -> 계속").isEqualTo(RoomStatus.PLAYING);

        mafiaRoomService.leaveRoom(roomId, citizens.get(1).getUser().getId());
        nextRequest();

        GameRoom room = em.find(GameRoom.class, roomId);
        assertThat(room.getRoomStatus()).as("마피아1 : 시민팀1 -> 즉시 종료").isEqualTo(RoomStatus.END);
        assertThat(room.getGamePhase()).isEqualTo(GamePhase.END);

        // 게임이 끝났으니 탈주자 행은 정리, 남은 2명은 다음 판을 위해 방에 남음
        assertThat(participants()).hasSize(2).noneMatch(GameParticipant::isLeftGame);
        participants().forEach(p ->
                assertThat(em.find(UserStatus.class, p.getUser().getId()).getStatus()).isEqualTo(UserOnlineStatus.IN_ROOM));
    }

    @Test
    @DisplayName("[수정] 유일한 마피아가 나가면 즉시 시민 승리")
    void mafiaLeaves_citizensWinImmediately() {
        mafiaRoomService.leaveRoom(roomId, withRole(Mafia_Role.MAFIA).getUser().getId());
        nextRequest();

        assertThat(em.find(GameRoom.class, roomId).getRoomStatus()).isEqualTo(RoomStatus.END);
    }

    @Test
    @DisplayName("[수정] 투표에서 지목된 사람이 투표 종료 전에 나가도 정산이 멈추지 않고 다음 단계(밤)로 넘어간다")
    void voteTargetLeavesDuringVote_gameContinues() {
        runLatestScheduled();   // 밤 종료 (행동 없음) -> 3초 뒤 낮 예약
        runLatestScheduled();   // 낮 시작
        runLatestScheduled();   // 낮 종료 -> 3초 뒤 투표 예약
        runLatestScheduled();   // 투표 시작
        nextRequest();
        assertThat(em.find(GameRoom.class, roomId).getGamePhase()).isEqualTo(GamePhase.VOTE);

        GameParticipant target = participants().stream()
                .filter(p -> p.getMafiaRole() == Mafia_Role.CITIZEN).findFirst().orElseThrow();
        participants().stream()
                .filter(p -> !p.getId().equals(target.getId()))
                .forEach(voter -> mafiaPlayService.processNominationVote(voter.getUser().getId(), vote(target.getId())));

        mafiaRoomService.leaveRoom(roomId, target.getUser().getId());   // 최다 득표자가 [나가기]
        nextRequest();

        int scheduledBeforeVoteEnd = scheduled.size();
        assertThatCode(this::runLatestScheduled).doesNotThrowAnyException();
        assertThat(scheduled).as("최후 변론 없이 다음 밤 예약").hasSize(scheduledBeforeVoteEnd + 1);
    }

    @Test
    @DisplayName("[수정] 게임 도중 전원이 나가면 방이 삭제된다")
    void everyoneLeaves_roomDeleted() {
        participants().forEach(p -> mafiaRoomService.leaveRoom(roomId, p.getUser().getId()));
        nextRequest();

        assertThat(em.find(GameRoom.class, roomId)).isNull();
    }

}
