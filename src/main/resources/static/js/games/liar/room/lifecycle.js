// 라이어 방 - 서버와 주고받는 동작: 방 정보·참가자 불러오기, 새로고침 복원, 시작·투표·추측·나가기

async function api(path, options = {}) {
    return fetch(`${LIAR_API}/${roomId}${path}`, {headers: authHeaders(!!options.body), ...options});
}

async function showError(response, fallback) {
    showToast(await readErrorMessage(response, fallback));
}

async function loadRoom() {
    const response = await api('');
    if (!response.ok) {
        alert('존재하지 않는 방입니다.');
        window.location.href = LOBBY_PAGE;
        return false;
    }
    state.room = await response.json();
    document.title = `LIAR GAME - ${state.room.roomName}`;
    el.roomTitle.textContent = state.room.roomName;
    el.modeBadge.textContent = `${state.room.modeName} 모드`;
    el.modeBadge.className = `mode-badge ${state.room.mode}`;
    el.modeBadge.hidden = false;
    el.categoryBadge.textContent = `📂 ${state.room.categoryName}`;
    el.categoryBadge.hidden = false;
    return true;
}

function setParticipants(list) {
    state.participants = list;
    const me = list.find(p => p.userId === myUserId);
    state.myParticipantId = me ? me.participantId : null;
    renderAll();
}

async function refreshParticipants() {
    const response = await api('/participants');
    if (response.ok) {
        setParticipants(await response.json());
    }
}

/** 입장·새로고침 직후: 진행 중인 게임이 있으면 내 카드와 남은 시간까지 복원 */
async function restoreGame() {
    const response = await api('/game');
    if (!response.ok) {
        return;
    }
    const view = await response.json();
    if (!view.playing) {
        return;
    }
    state.phase = view.phase;
    state.round = view.round;
    state.speakerId = view.speakerId;
    state.order = view.order || [];
    state.removedIds = new Set(view.removedParticipantIds || []);
    state.myCard = view.myCard;
    state.canGuess = view.canGuess;
    state.myVote = view.myVote;
    state.myParticipantId = view.myParticipantId;
    syncClock(view.endsAt, view.serverNow);
    renderAll();
    setCardOpen(view.phase === 'CARD');
}

async function startGame() {
    el.startBtn.disabled = true;
    const response = await api('/start', {method: 'POST'});
    if (!response.ok) {
        await showError(response, '게임을 시작하지 못했어요.');
        renderStartArea();
    }
}

async function vote(targetParticipantId) {
    const response = await api('/vote', {method: 'POST', body: JSON.stringify({targetParticipantId})});
    if (!response.ok) {
        await showError(response, '투표하지 못했어요.');
        return;
    }
    state.myVote = targetParticipantId;
    renderPlayers();
}

async function submitGuess(event) {
    event.preventDefault();
    const word = el.guessInput.value.trim();
    if (!word) {
        return;
    }
    const response = await api('/guess', {method: 'POST', body: JSON.stringify({word})});
    if (!response.ok) {
        await showError(response, '제출하지 못했어요.');
        return;
    }
    el.guessInput.value = '';
    state.canGuess = false;
    renderGuessBox();
}

async function leaveRoom() {
    const message = playingNow()
        ? '게임 진행 중에 나가면 탈주 처리(패배)돼요. 정말 나가시겠어요?'
        : '정말 방을 나가시겠어요?';
    if (!confirm(message)) {
        return;
    }
    const response = await api('/leave', {method: 'DELETE'});
    if (!response.ok) {
        await showError(response, '방 나가기에 실패했어요.');
        return;
    }
    if (state.stompClient && state.stompClient.connected) {
        state.stompClient.disconnect();
    }
    window.location.href = LOBBY_PAGE;
}
