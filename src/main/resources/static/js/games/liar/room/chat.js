// 라이어 방 - 채팅 (설명 발언·일반 채팅·시스템 안내). 보낼 수 있는지는 서버가 최종 검사하고, 여기서는 입력창만 맞춰 둔다.

function canIChatNow() {
    if (isMeGone()) {
        return false;
    }
    switch (state.phase) {
        case 'EXPLAIN':
            return state.speakerId === state.myParticipantId;
        case 'CARD':
        case 'GUESS':
            return false;
        default:
            return true;
    }
}

function updateChatInput() {
    const allowed = canIChatNow();
    el.chatInput.disabled = !allowed;
    el.chatSendBtn.disabled = !allowed;
    el.chatInput.placeholder = allowed ? '메시지 입력'
        : (state.phase === 'EXPLAIN' ? '다른 사람의 설명 차례예요' : '지금은 채팅할 수 없어요');
    if (allowed && state.phase === 'EXPLAIN') {
        el.chatInput.focus();
    }
}

function appendChat(message) {
    const bubble = document.createElement('div');
    const mine = message.participantId && message.participantId === state.myParticipantId;
    if (message.type === 'SYSTEM') {
        bubble.className = 'msg system';
        bubble.textContent = message.message;
    } else {
        bubble.className = 'msg' + (message.type === 'SPEECH' ? ' speech' : '') + (mine ? ' mine' : '');
        const who = document.createElement('span');
        who.className = 'who';
        who.textContent = (message.type === 'SPEECH' ? '🎤 ' : '') + message.nickname;
        const body = document.createElement('span');
        body.textContent = message.message;
        bubble.append(who, body);
    }
    const atBottom = el.chatLog.scrollHeight - el.chatLog.scrollTop - el.chatLog.clientHeight < 80;
    el.chatLog.appendChild(bubble);
    if (atBottom || mine) {
        el.chatLog.scrollTop = el.chatLog.scrollHeight;
    }
}

function sendChat(event) {
    event.preventDefault();
    const text = el.chatInput.value.trim();
    if (!text || !state.stompClient || !state.stompClient.connected) {
        return;
    }
    state.stompClient.send(`/app/liar/${roomId}/chat`, {}, JSON.stringify({message: text}));
    el.chatInput.value = '';
}
