// 라이어 방 - 참가자 목록 (방장, 나감/제거, 설명 순서, 투표 버튼)

const AVATAR_COLORS = ['#4d96ff', '#ff6b9d', '#4ecdc4', '#9b5de5', '#ff9f43', '#6bcb77', '#ef476f', '#3a86ff'];

function isGone(participant) {
    return participant.left || state.removedIds.has(participant.participantId);
}

function amIHost() {
    const me = state.participants.find(p => p.participantId === state.myParticipantId);
    return !!me && me.host;
}

function playingNow() {
    return state.phase !== 'WAITING' && state.phase !== 'END';
}

function activeCount() {
    return state.participants.filter(p => !isGone(p)).length;
}

function createPlayerRow(participant, index) {
    const row = document.createElement('div');
    row.className = 'player';
    if (participant.participantId === state.myParticipantId) {
        row.classList.add('me');
    }
    if (isGone(participant)) {
        row.classList.add('gone');
    }
    if (state.phase === 'EXPLAIN' && participant.participantId === state.speakerId) {
        row.classList.add('speaking');
    }
    if (state.phase === 'VOTE' && participant.participantId === state.myVote) {
        row.classList.add('voted');
    }

    const avatar = document.createElement('div');
    avatar.className = 'avatar';
    avatar.style.backgroundColor = AVATAR_COLORS[index % AVATAR_COLORS.length];
    avatar.textContent = participant.nickname.charAt(0);

    const info = document.createElement('div');
    info.className = 'info';
    const name = document.createElement('span');
    name.className = 'name';
    name.textContent = participant.nickname;
    const tags = document.createElement('span');
    tags.className = 'tags';
    const tagTexts = [];
    if (participant.host) {
        tagTexts.push('👑 방장');
    }
    if (participant.participantId === state.myParticipantId) {
        tagTexts.push('나');
    }
    if (participant.left) {
        tagTexts.push('나감');
    } else if (state.removedIds.has(participant.participantId)) {
        tagTexts.push('제거됨');
    }
    tags.textContent = tagTexts.join(' · ');
    info.append(name, tags);
    row.append(avatar, info);

    const orderIndex = state.order.findIndex(o => o.participantId === participant.participantId);
    if (state.phase === 'EXPLAIN' && orderIndex >= 0 && !isGone(participant)) {
        const badge = document.createElement('div');
        badge.className = 'order-badge';
        badge.textContent = orderIndex + 1;
        row.appendChild(badge);
    }

    const canVote = state.phase === 'VOTE' && !isGone(participant)
        && participant.participantId !== state.myParticipantId && !isMeGone();
    if (canVote) {
        const voteBtn = document.createElement('button');
        voteBtn.type = 'button';
        voteBtn.className = 'toy-btn small vote-btn ' + (participant.participantId === state.myVote ? 'pink' : 'white');
        voteBtn.textContent = participant.participantId === state.myVote ? '✔ 지목함' : '지목';
        voteBtn.addEventListener('click', () => vote(participant.participantId));
        row.appendChild(voteBtn);
    }
    return row;
}

function isMeGone() {
    const me = state.participants.find(p => p.participantId === state.myParticipantId);
    return !me || isGone(me);
}

function renderPlayers() {
    el.playerList.replaceChildren(...state.participants.map(createPlayerRow));
    const voteText = state.phase === 'VOTE' && state.voteStatus
        ? ` · 투표 ${state.voteStatus.voted}/${state.voteStatus.total}` : '';
    el.playerCount.textContent = `(${activeCount()}명${voteText})`;
}
