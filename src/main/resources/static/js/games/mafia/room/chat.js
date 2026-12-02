// 마피아 방 - 일반 채팅·마피아 채팅·시스템 메시지
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

function addSystemChat(message) {

    const messageElement =
        document.createElement('div');

    messageElement.textContent =
        message;

    messageElement.style.fontWeight = 'bold';

    chatMessages.appendChild(messageElement);

    chatMessages.scrollTop =
        chatMessages.scrollHeight;
}

function setGeneralChatState(enabled) {

    chatInput.disabled = !enabled;

    if (!enabled) {
        chatInput.placeholder =
            '현재는 전체 채팅을 사용할 수 없습니다.';
    } else {
        chatInput.placeholder =
            '메시지를 입력하세요.';
    }
}

function handleChatMessage(data) {

    const messageElement = document.createElement('div');

    messageElement.textContent =
        `${data.senderName} : ${data.message}`;

    chatMessages.appendChild(messageElement);

    chatMessages.scrollTop =
        chatMessages.scrollHeight;
}

function handleMafiaChatMessage(data) {

    const messageElement =
        document.createElement('div');

    messageElement.textContent =
        `${data.senderName} : ${data.message}`;

    mafiaChatMessages.appendChild(messageElement);

    mafiaChatMessages.scrollTop =
        mafiaChatMessages.scrollHeight;
}

function sendChat() {

    const message = chatInput.value.trim();

    if (!message) {
        return;
    }

    if (!stompClient || !stompClient.connected) {
        alert('서버에 연결되지 않았습니다.');
        return;
    }

    stompClient.send(
        `/app/room/${roomId}/chat`,
        {},
        JSON.stringify({
            message: message
        })
    );

    chatInput.value = '';
}

function sendMafiaChat() {

    const message = mafiaChatInput.value.trim();

    if (!message) return;

    if (!stompClient || !stompClient.connected) {
        alert('서버에 연결되지 않았습니다.');
        return;
    }

    if (myRoleValue !== 'MAFIA') {
        return;
    }

    stompClient.send(
        `/app/room/${roomId}/mafia-chat`,
        {},
        JSON.stringify({
            message: message
        })
    );

    mafiaChatInput.value = '';
}
