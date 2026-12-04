// 라이어 방 - 웹소켓 연결과 채널 구독 (받은 메시지를 각 처리기로 전달)
//   /sub/room/{id}/participants  참가자 목록 (역할 없음)
//   /sub/room/{id}/liar          PHASE / VOTE_COUNT / GAME_END / GAME_ABORTED
//   /sub/room/{id}/chat          SPEECH / CHAT / SYSTEM
//   /user/queue/liar-card        내 카드 (나에게만)
//   /user/queue/liar-notice      나에게만 오는 알림 (추측 기회 등)

function connectWebSocket() {
    const client = Stomp.over(new SockJS('/ws'));
    client.debug = null;
    state.stompClient = client;

    client.connect(
        stompHeaders(),
        async () => {
            subscribeRoom(client);
            // 구독을 마친 뒤에 현재 상태를 받아야 그 사이에 온 방송을 놓치지 않는다
            await refreshParticipants();
            await restoreGame();
        },
        () => {
            showToast('서버와 연결이 끊겼어요. 다시 연결하는 중...');
            setTimeout(connectWebSocket, 3000);
        }
    );
}

function subscribeRoom(client) {
    client.subscribe(`/sub/room/${roomId}/participants`, message => setParticipants(JSON.parse(message.body)));

    client.subscribe(`/sub/room/${roomId}/liar`, message => {
        const data = JSON.parse(message.body);
        switch (data.type) {
            case 'PHASE': return handlePhase(data);
            case 'VOTE_COUNT': return handleVoteCount(data);
            case 'GAME_END': return handleGameEnd(data);
            case 'GAME_ABORTED': return handleGameAborted(data);
        }
    });

    client.subscribe(`/sub/room/${roomId}/chat`, message => appendChat(JSON.parse(message.body)));
    client.subscribe('/user/queue/liar-card', message => receiveCard(JSON.parse(message.body)));
    client.subscribe('/user/queue/liar-notice', message => handleNotice(JSON.parse(message.body)));
}
