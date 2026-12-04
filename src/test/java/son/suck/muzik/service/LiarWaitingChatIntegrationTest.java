package son.suck.muzik.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import son.suck.muzik.domain.*;
import son.suck.muzik.dto.LiarChatMessage;
import son.suck.muzik.dto.LiarCreateRoomRequest;
import son.suck.muzik.repository.UsersRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/**
 * 대기 중 채팅을 "트랜잭션 없이" 호출한다 (실제 웹소켓 처리와 같은 조건).
 *
 * @DataJpaTest 기반 테스트는 전체가 하나의 트랜잭션이라 지연 로딩이 항상 성공해서,
 * 닉네임을 지연 로딩하다 LazyInitializationException 으로 메시지가 사라지던 문제를 잡지 못했다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:waitchat;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER,VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class LiarWaitingChatIntegrationTest {

    @Autowired
    LiarRoomService liarRoomService;
    @Autowired
    LiarGameService liarGameService;
    @Autowired
    UsersRepository usersRepository;
    @Autowired
    TransactionTemplate transactionTemplate;
    @MockitoSpyBean
    SimpMessagingTemplate messagingTemplate;

    @Test
    @DisplayName("대기 중 채팅: 트랜잭션 밖(웹소켓 처리 조건)에서도 닉네임과 함께 방송된다")
    void waitingChatWorksOutsideTransaction() {
        Users host = transactionTemplate.execute(s -> {
            Users user = Users.builder().loginId("waitchat_host").password("pw").nickname("대기방장").build();
            user.setUserStatus(UserStatus.builder().status(UserOnlineStatus.ONLINE).build());
            return usersRepository.save(user);
        });
        LiarCreateRoomRequest request = new LiarCreateRoomRequest();
        request.setRoomName("대기 채팅");
        request.setMaxPlayers(4);
        request.setMode(LiarMode.NORMAL);
        Long roomId = liarRoomService.createRoom(request, host.getId()).getRoomId();

        liarGameService.sendChat(roomId, host.getId(), "안녕하세요");

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq("/sub/room/" + roomId + "/chat"), payload.capture());
        LiarChatMessage sent = (LiarChatMessage) payload.getValue();
        assertThat(sent.type()).isEqualTo("CHAT");
        assertThat(sent.nickname()).isEqualTo("대기방장");
        assertThat(sent.message()).isEqualTo("안녕하세요");
    }
}
