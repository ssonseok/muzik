package son.suck.muzik.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@EqualsAndHashCode(of = "id")
public class GameParticipant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "participant_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "room_id", nullable = false)
    private GameRoom gameRoom;

    @Column(nullable = false)
    private boolean isHost; // 방장 여부 (true면 방장, false면 일반 참여자)

    @Column(nullable = false)
    private int currentScore; // 게임 중 실시간 획득 점수 (웹소켓 스코어보드용)

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Mafia_Role mafiaRole;

    @Column(nullable = false)
    private boolean isAlive = true;

    @Column(nullable = false)
    private boolean isSoldierShieldUsed = false;

    /**
     * 진행 중인 게임에서 나감(탈주). 게임이 그 사람을 참조하고 있을 수 있어(밤 지목, 투표)
     * 행을 바로 지우지 않고 표시만 해 두었다가 게임이 끝나면 정리한다.
     * 운영 DB 에는 ddl-auto 로 추가되므로 기존 행이 깨지지 않게 기본값을 둔다.
     */
    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean leftGame = false;

    @Builder
    public GameParticipant(Users user, GameRoom gameRoom, boolean isHost) {
        this.user = user;
        this.gameRoom = gameRoom;
        this.isHost = isHost;
        this.currentScore = 0;
        this.isAlive = true;
        this.isSoldierShieldUsed = false;
    }

    public void assignRole(Mafia_Role role) {
        this.mafiaRole = role;
    }

    public void die() {
        this.isAlive = false;
    }

    public void addScore(int score) {
        this.currentScore += score;
    }

    // 원래 방장이 나가서 방장이 위임되거나 할 때 사용할 방장 권한 변경 메서드
    public void updateHost(boolean isHost) {
        this.isHost = isHost;
    }

    // 다음 판 시작할 때 점수 초기화용 메서드
    public void resetScore() {
        this.currentScore = 0;
    }

    /** 게임 도중 이탈: 사망으로 취급하고 방장 권한을 내려놓는다 */
    public void leaveDuringGame() {
        this.leftGame = true;
        this.isAlive = false;
        this.isHost = false;
    }

    public void useSoldierShield() {
        this.isSoldierShieldUsed = true;
    }
    //다시하기 역할,군인쉴드등등 초기화
    public void resetGameState() {
        this.mafiaRole = null;
        this.isAlive = true;
        this.isSoldierShieldUsed = false;
        this.currentScore = 0;
    }
}
