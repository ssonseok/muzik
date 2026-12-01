package son.suck.muzik.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import son.suck.muzik.domain.GameParticipant;

import java.util.List;
import java.util.Optional;

public interface GameParticipantRepository extends JpaRepository<GameParticipant, Long> {
    // 특정 게임방에 참여 중인 유저 목록 전체 조회 (실시간 점수 및 인원 갱신용)
    List<GameParticipant> findByGameRoomId(Long roomId);

    // 특정 유저가 이미 다른 방에 들어가 있는지 검증할 때 사용
    Optional<GameParticipant> findByUserId(Long userId);
    // 특정 방에 있는 특정 유저의 참여 정보 단건 조회 (퇴장 처리용)
    Optional<GameParticipant> findByGameRoomIdAndUserId(Long roomId, Long userId);
    //1차투표때 닉네임 가져오려고
    @Query("""
        select gp
        from GameParticipant gp
        join fetch gp.user
        where gp.id = :participantId
    """)
    Optional<GameParticipant> findByIdWithUser(
            @Param("participantId") Long participantId
    );
    //참가자 목록/최종결과(생존여부,직업,닉네임 등등) - 유저를 fetch join 해서 N+1 방지, 입장 순서대로
    @Query("""
    select gp
    from GameParticipant gp
    join fetch gp.user
    where gp.gameRoom.id = :roomId
    order by gp.id
""")
    List<GameParticipant> findByGameRoomIdWithUser(
            @Param("roomId") Long roomId
    );

    //내 정보 조회 - 닉네임(user)과 게임 단계(gameRoom)를 한 번에 조회 (기존: 지연 로딩으로 3쿼리)
    @Query("""
    select gp
    from GameParticipant gp
    join fetch gp.user
    join fetch gp.gameRoom
    where gp.gameRoom.id = :roomId and gp.user.id = :userId
""")
    Optional<GameParticipant> findByGameRoomIdAndUserIdWithUserAndRoom(
            @Param("roomId") Long roomId,
            @Param("userId") Long userId
    );
}
