// 노래 퀴즈 방 - 턴테이블(재생 표시)·점수판·채팅. 정답 판정·점수 계산은 모두 서버가 한다.

// 이 페이지는 자체 웹소켓이 있어 config.js 의 접속 연결을 생략
window.HAS_OWN_SOCKET = true;

const roomId = parseInt(new URLSearchParams(window.location.search).get('roomId'));
const myUserId = Number(localStorage.getItem('userId'));

const deckEl = document.getElementById('deck');
const chatBox = document.getElementById('chatBox');
const statusText = document.getElementById('gameStatusText');
const scoreboardEl = document.getElementById('scoreboard');

let stompClient = null;
let ytPlayer = null;
let isPlayerReady = false;
let totalRounds = 0;          // 이번 판 출제 곡 수 (방 정보 또는 시작 메시지에서)
let detailTimer = null;

if (!roomId) {
    alert('잘못된 접근입니다. 방 정보가 없습니다.');
    window.location.href = 'lobby.html';
} else if (requireLogin('잘못된 접근입니다. 다시 로그인해 주세요.')) {
    document.getElementById('myInfo').textContent = localStorage.getItem('nickname') || '';
    document.getElementById('roomTitle').textContent = `#${roomId}`;
}

// ---------------- 유튜브 재생 ----------------

function onYouTubeIframeAPIReady() {
    ytPlayer = new YT.Player('youtubePlayer', {
        height: '0',
        width: '0',
        events: {
            onReady: function () {
                isPlayerReady = true;
                ytPlayer.setVolume(currentVolume());
            }
        }
    });
}

function currentVolume() {
    return document.getElementById('volumeSlider').value || 50;
}

function changeVolume(volume) {
    document.getElementById('volumeValue').textContent = `${volume}%`;
    if (ytPlayer && typeof ytPlayer.setVolume === 'function') {
        ytPlayer.setVolume(volume);
    }
}

function playSong(youtubeId) {
    if (ytPlayer && isPlayerReady) {
        ytPlayer.loadVideoById(youtubeId);
        ytPlayer.setVolume(currentVolume());
        ytPlayer.playVideo();
    }
}

// ---------------- 화면: 턴테이블·진행도 ----------------

/** LP 가 돌고 이퀄라이저가 움직이는지 (곡이 나오는 동안) */
function setPlaying(playing) {
    deckEl.classList.toggle('playing', playing);
}

function setRound(round) {
    const total = totalRounds || '?';
    document.getElementById('progressText').textContent = `${round} / ${total}`;
    document.getElementById('progressFill').style.width = totalRounds ? `${Math.min(100, round / totalRounds * 100)}%` : '0%';
}

function resetRound() {
    document.getElementById('progressText').textContent = totalRounds ? `- / ${totalRounds}` : '- / -';
    document.getElementById('progressFill').style.width = '0%';
}

// ---------------- 화면: 점수판 (GET /api/rooms/{id} 의 참가자별 점수) ----------------

function createPlayerRow(participant, rank, maxScore) {
    const row = document.createElement('div');
    row.className = 'player' + (participant.userId === myUserId ? ' me' : '') + (rank === 1 && participant.currentScore > 0 ? ' first' : '');

    const rankBadge = document.createElement('div');
    rankBadge.className = 'rank';
    rankBadge.textContent = rank;

    const info = document.createElement('div');
    info.style.minWidth = '0';
    const name = document.createElement('div');
    name.className = 'player-name';
    name.textContent = participant.nickname;
    const tags = [participant.host ? '👑 방장' : null, participant.userId === myUserId ? '나' : null].filter(Boolean);
    if (tags.length > 0) {
        const tag = document.createElement('span');
        tag.className = 'tag';
        tag.textContent = tags.join(' · ');
        name.appendChild(tag);
    }
    const bar = document.createElement('div');
    bar.className = 'score-bar';
    const fill = document.createElement('span');
    fill.style.width = maxScore > 0 ? `${participant.currentScore / maxScore * 100}%` : '0%';
    bar.appendChild(fill);
    info.append(name, bar);

    const score = document.createElement('div');
    score.className = 'score';
    score.append(String(participant.currentScore), Object.assign(document.createElement('small'), {textContent: '점'}));

    row.append(rankBadge, info, score);
    return row;
}

function renderScoreboard(detail) {
    // 서버 JSON 에서는 isHost 가 host 로 내려온다 (Lombok boolean getter)
    const participants = (detail.participants || []).map(p => ({...p, host: p.host ?? p.isHost}));
    const sorted = [...participants].sort((a, b) => b.currentScore - a.currentScore);
    const maxScore = sorted.length > 0 ? sorted[0].currentScore : 0;

    document.getElementById('playerCount').textContent = `${participants.length} / ${detail.maxPlayers}명`;
    scoreboardEl.replaceChildren(...sorted.map((p, index) => {
        // 동점은 같은 순위
        const rank = sorted.findIndex(other => other.currentScore === p.currentScore) + 1;
        return createPlayerRow(p, rank, maxScore);
    }));

    if (detail.musicCount && !totalRounds) {
        totalRounds = detail.musicCount;
        resetRound();
    }
}

async function fetchRoomDetail() {
    try {
        const response = await fetch(`${API_BASE}/rooms/${roomId}`, {headers: authHeaders()});
        if (response.ok) {
            renderScoreboard(await response.json());
        }
    } catch (error) {
        // 점수판만 갱신되지 않는다. 게임 진행에는 영향 없음
    }
}

/** 점수·참가자가 바뀌는 순간마다 호출 (짧은 시간에 여러 번 와도 한 번만 조회) */
function scheduleRoomDetail() {
    clearTimeout(detailTimer);
    detailTimer = setTimeout(fetchRoomDetail, 250);
}

// ---------------- 화면: 채팅 ----------------

function appendMessage(className, text, who) {
    const bubble = document.createElement('div');
    bubble.className = `msg ${className}`;
    if (who) {
        const name = document.createElement('span');
        name.className = 'who';
        name.textContent = who;
        bubble.appendChild(name);
    }
    bubble.append(text);
    const atBottom = chatBox.scrollHeight - chatBox.scrollTop - chatBox.clientHeight < 100;
    chatBox.appendChild(bubble);
    if (atBottom || className.includes('mine')) {
        chatBox.scrollTop = chatBox.scrollHeight;
    }
}

function handleIncomingMessage(data) {
    if (data.message) {
        switch (data.type) {
            case 'TALK': {
                const mine = data.senderId && Number(data.senderId) === myUserId;
                appendMessage(mine ? 'mine' : '', data.message, data.sender || '알림');
                break;
            }
            case 'ANSWER_AND_NEXT': appendMessage('correct', data.message); break;
            case 'SKIP_AND_NEXT': appendMessage('skip', data.message); break;
            case 'START': appendMessage('start', data.message); break;
            case 'GAME_END': appendMessage('end', data.message); break;
            case 'ENTER':
            case 'LEAVE': appendMessage('sys', data.message); break;
            default: appendMessage('sys', data.message);
        }
    }

    switch (data.type) {
        case 'START': {
            const match = /\(\d+\/(\d+)/.exec(data.message || '');   // "게임이 시작되었습니다! (1/N 라운드)"
            totalRounds = match ? Number(match[1]) : totalRounds;
            break;
        }
        default:
    }

    if (data.youtubeId) {
        playSong(data.youtubeId);
        setPlaying(true);
        const round = data.round || 1;
        statusText.textContent = `🎵 ${round}라운드 진행 중!`;
        setRound(round);
    }

    if (data.type === 'GAME_END') {
        if (ytPlayer && isPlayerReady) {
            ytPlayer.stopVideo();
        }
        setPlaying(false);
        statusText.textContent = '🏆 게임이 종료되었습니다!';
        resetRound();
        totalRounds = 0;   // 다음 판은 다시 방 정보·시작 메시지로 정한다
    }

    // 참가자·점수가 바뀌는 이벤트에서만 점수판을 다시 불러온다
    if (['ENTER', 'LEAVE', 'START', 'ANSWER_AND_NEXT', 'GAME_END'].includes(data.type)) {
        scheduleRoomDetail();
    }
}

// ---------------- 서버로 보내기 ----------------

function sendChat(event) {
    event.preventDefault();
    const input = document.getElementById('chatInput');
    const content = input.value.trim();
    if (content && stompClient) {
        stompClient.send('/app/game/chat', {}, JSON.stringify({type: 'TALK', message: content}));
        input.value = '';
    }
}

function sendStart() {
    if (stompClient) {
        stompClient.send('/app/game/chat', {}, JSON.stringify({type: 'START', message: '게임 시작'}));
    }
}

function sendSkip() {
    if (stompClient) {
        stompClient.send('/app/game/chat', {}, JSON.stringify({type: 'SKIP', message: '스킵 투표'}));
    }
}

async function leaveRoom() {
    try {
        await fetch(`${API_BASE}/rooms/${roomId}/leave`, {method: 'POST', headers: authHeaders()});
    } catch (error) {
        // 나가는 중이므로 실패해도 화면은 로비로 간다 (서버가 연결 끊김으로 정리)
    } finally {
        if (stompClient) {
            try {
                stompClient.disconnect();
            } catch (e) {
                // 이미 끊김
            }
        }
        window.location.href = 'lobby.html';
    }
}

// ---------------- 웹소켓 ----------------

function connectGameSocket() {
    const socket = new SockJS(`${SERVER_URL}/ws`);
    stompClient = Stomp.over(socket);
    stompClient.debug = null;

    // 보낸 사람 정보는 서버가 이 토큰으로 판단함 (senderId/sender 를 보내지 않음)
    stompClient.connect(stompHeaders(), function () {
        stompClient.subscribe(`/topic/rooms/${roomId}`, function (message) {
            handleIncomingMessage(JSON.parse(message.body));
        });
        stompClient.send('/app/game/chat', {}, JSON.stringify({type: 'ENTER', roomId: roomId}));
        fetchRoomDetail();
    }, function () {
        appendMessage('sys', '서버와 연결이 끊겼어요. 새로고침해 주세요.');
    });
}

// ---------------- 시작 ----------------

document.getElementById('startBtn').addEventListener('click', sendStart);
document.getElementById('skipBtn').addEventListener('click', sendSkip);
document.getElementById('leaveBtn').addEventListener('click', leaveRoom);
document.getElementById('chatForm').addEventListener('submit', sendChat);
document.getElementById('volumeSlider').addEventListener('input', event => changeVolume(event.target.value));

if (roomId) {
    connectGameSocket();
}
