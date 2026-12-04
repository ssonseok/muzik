// 라이어 방 - 단계 변경과 게임 종료 처리, 화면 전체 다시 그리기

function currentSpeakerName() {
    const speaker = state.order.find(o => o.participantId === state.speakerId);
    return speaker ? speaker.nickname : '';
}

function renderOrderChips() {
    const show = state.phase === 'EXPLAIN' && state.order.length > 0;
    el.orderChips.hidden = !show;
    if (!show) {
        return;
    }
    const currentIndex = state.order.findIndex(o => o.participantId === state.speakerId);
    el.orderChips.replaceChildren(...state.order.map((entry, index) => {
        const chip = document.createElement('span');
        chip.className = 'chip' + (index === currentIndex ? ' current' : '') + (index < currentIndex ? ' done' : '');
        chip.textContent = `${index + 1}. ${entry.nickname}`;
        return chip;
    }));
}

function renderTurnBanner() {
    const banner = el.turnBanner;
    const explaining = state.phase === 'EXPLAIN' && state.speakerId;
    banner.classList.toggle('show', !!explaining);
    if (!explaining) {
        return;
    }
    const mine = state.speakerId === state.myParticipantId;
    banner.classList.toggle('mine', mine);
    banner.textContent = mine ? '🎤 당신의 차례예요!' : `🎤 ${currentSpeakerName()}님이 설명하는 중...`;
}

function renderStartArea() {
    const waiting = state.phase === 'WAITING';
    el.startArea.hidden = !(waiting && amIHost());
    if (!state.room) {
        return;
    }
    const need = MODE_MIN_PLAYERS[state.room.mode];
    const count = state.participants.length;
    el.startBtn.disabled = count < need;
    el.startHint.textContent = count < need ? `${state.room.modeName} 모드는 ${need}명부터 시작할 수 있어요 (현재 ${count}명)` : '';
}

function renderGuessBox() {
    const show = state.phase === 'GUESS' && state.canGuess;
    el.guessBox.classList.toggle('show', show);
    if (show) {
        el.guessCategory.textContent = state.myCard ? state.myCard.category : '';
        el.guessInput.focus();
    }
}

/** 상태에 맞춰 화면 전체를 다시 그린다 */
function renderAll() {
    el.phaseTitle.textContent = PHASE_TITLES[state.phase] || '';
    el.roundText.textContent = playingNow() && state.round > 1 ? `${state.round}번째 설명` : '';
    el.phaseHint.textContent = PHASE_HINTS[state.phase] || '';
    renderOrderChips();
    renderTurnBanner();
    renderStartArea();
    renderGuessBox();
    renderCard();
    renderPlayers();
    updateChatInput();
    updateTimer();
}

/** 단계 방송 (type = PHASE) */
function handlePhase(message) {
    const previousSpeaker = state.speakerId;
    state.phase = message.phase;
    state.round = message.round;
    state.speakerId = message.speakerId;
    syncClock(message.endsAt, message.serverNow);
    if (message.phase === 'EXPLAIN' && message.order && message.order.length > 0) {
        state.order = message.order;
    }
    if (message.phase !== 'VOTE') {
        state.myVote = null;
        state.voteStatus = null;
    }
    if (message.phase !== 'GUESS') {
        state.canGuess = false;
    }

    // 카드 확인 단계에는 자동으로 뒤집어 보여 주고, 끝나면 다시 덮는다
    if (message.phase === 'CARD' && !state.cardAutoFlipped) {
        state.cardAutoFlipped = true;
        setCardOpen(true);
    } else if (message.phase === 'EXPLAIN') {
        setCardOpen(false);
    }

    if (message.phase === 'EXPLAIN' && state.speakerId === state.myParticipantId && previousSpeaker !== state.speakerId) {
        playTurnSound();
    }
    renderAll();
}

/** 서버 알림 (/user/queue/liar-notice) */
function handleNotice(notice) {
    if (notice.type === 'GUESS_CHANCE') {
        state.canGuess = true;
        renderGuessBox();
    }
    showToast(notice.message);
}

function handleVoteCount(message) {
    state.voteStatus = {voted: message.voted, total: message.total};
    renderPlayers();
}

/** 게임 종료: 처음으로 라이어·스파이·제시어를 공개한다 */
function handleGameEnd(message) {
    state.phase = 'WAITING';
    state.speakerId = null;
    state.order = [];
    state.endsAt = 0;
    state.myCard = null;
    state.canGuess = false;
    state.myVote = null;
    state.voteStatus = null;
    state.removedIds = new Set();
    setCardOpen(false);

    const liarWon = message.winner === 'LIAR';
    el.resultTitle.textContent = liarWon ? '😈 라이어 편 승리!' : '🎉 시민 승리!';
    el.resultTitle.className = 'result-title ' + (liarWon ? 'liar' : 'citizen');
    el.resultReason.textContent = message.reason;

    const lines = [`📂 카테고리: <b>${escapeHtml(message.category)}</b>`, `🔤 제시어: <b>${escapeHtml(message.word)}</b>`];
    if (message.foolWord) {
        lines.push(`🤪 바보가 받은 단어: <b>${escapeHtml(message.foolWord)}</b>`);
    }
    lines.push(`🎭 ${message.mode === 'FOOL' ? '바보' : '라이어'}: <b>${escapeHtml(message.liarNickname)}</b>`);
    if (message.spyNickname) {
        lines.push(`🕵 스파이: <b>${escapeHtml(message.spyNickname)}</b>`);
    }
    el.resultReveal.innerHTML = lines.join('<br>');
    el.resultModal.classList.add('show');

    renderAll();
    refreshParticipants();   // 나간 사람이 정리되고 방장이 바뀌었을 수 있다
}

/** 오류로 게임이 중단됨 */
function handleGameAborted(message) {
    state.phase = 'WAITING';
    state.myCard = null;
    state.canGuess = false;
    state.endsAt = 0;
    showToast(message.message);
    renderAll();
    refreshParticipants();
}
