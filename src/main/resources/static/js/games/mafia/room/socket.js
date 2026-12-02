// 마피아 방 - 웹소켓 연결과 방 채널 구독 (받은 메시지를 각 처리기로 전달)
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

function connectWebSocket() {

    /*
     * 현재 프로젝트의 WebSocket endpoint가
     * /ws 이므로 SockJS로 연결한다.
     */

    const socket = new SockJS('/ws');

    stompClient = Stomp.over(socket);

    stompClient.connect(
        stompHeaders(),
        function (frame) {

            gameMessage.textContent =
                '게임 서버에 연결되었습니다.';

            subscribeRoom();

        },
        function (error) {

            console.error('STOMP 연결 실패:', error);

            gameMessage.textContent =
                '게임 서버 연결에 실패했습니다.';
        }
    );
}

function subscribeRoom() {

    // ============================
    // Phase
    // ============================

    stompClient.subscribe(
        `/sub/room/${roomId}/phase`,
        function (message) {

            const data = JSON.parse(message.body);

            handlePhase(data);
        }
    );

    // ============================
    // Participants
    // ============================

    stompClient.subscribe(
        `/sub/room/${roomId}/participants`,
        function (message) {

            // 서버가 참가자 목록 자체를 보내줌 -> 다시 조회(HTTP 2건)하지 않고 바로 그린다
            const participants = JSON.parse(message.body);

            renderParticipants(participants);
            applyMyHostFromParticipants(participants);
        }
    );

    // ============================
    // Game
    // ============================

    stompClient.subscribe(
        `/sub/room/${roomId}/game`,
        function (message) {

            const data = JSON.parse(message.body);

            handleGameMessage(data);
        }
    );

    // ============================
    // Chat
    // ============================

    stompClient.subscribe(
        `/sub/room/${roomId}/chat`,
        function (message) {

            const data = JSON.parse(message.body);

            handleChatMessage(data);
        }
    );
    stompClient.subscribe(
        `/sub/room/${roomId}/game-end`,
        function (message) {

            const data = JSON.parse(message.body);

            handleGameEnd(data);
        }
    );

    // ============================
    // 개인 메시지 (/user/queue/**)
    // 서버가 "지금 그 역할인 사람"에게만 보내므로 역할과 무관하게 한 번만 구독한다.
    // ============================

    stompClient.subscribe('/user/queue/mafia-chat', function (message) {
        handleMafiaChatMessage(JSON.parse(message.body));
    });

    stompClient.subscribe('/user/queue/police', function (message) {
        handlePoliceInvestigationResult(JSON.parse(message.body));
    });

    stompClient.subscribe('/user/queue/soldier', function (message) {
        handleSoldierShieldMessage(JSON.parse(message.body));
    });

}
