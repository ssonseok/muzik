// 마피아 방 - 일반 채팅·마피아 채팅·시스템 메시지
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

/** 채팅창에 말풍선 하나 추가. who 가 있으면 보낸 사람 이름 표시, mine 이면 오른쪽 정렬 */
function appendChatMessage(container, text, {who = null, mine = false, system = false} = {}) {

    const messageElement = document.createElement('div');
    messageElement.className = 'chat-msg' + (system ? ' system' : '') + (mine ? ' mine' : '');

    if (who) {
        const name = document.createElement('span');
        name.className = 'who';
        name.textContent = who;
        messageElement.appendChild(name);
    }
    messageElement.append(text);

    container.appendChild(messageElement);
    container.scrollTop = container.scrollHeight;
}

function isMyMessage(senderName) {
    return senderName === localStorage.getItem('nickname');
}

function addSystemChat(message) {
    appendChatMessage(chatMessages, message, {system: true});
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
    appendChatMessage(chatMessages, data.message, {who: data.senderName, mine: isMyMessage(data.senderName)});
}

function handleMafiaChatMessage(data) {
    appendChatMessage(mafiaChatMessages, data.message, {who: data.senderName, mine: isMyMessage(data.senderName)});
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
