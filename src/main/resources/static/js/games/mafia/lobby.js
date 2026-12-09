// 마피아 로비 - 방 목록(사건 파일), 방 만들기, 입장, 친구 패널

const ROOMS_API = `${API_BASE}/mafia/rooms`;
const MIN_PLAYERS_TO_START = 4;

const myInfo = document.getElementById('myInfo');
const roomListEl = document.getElementById('roomList');
const friendList = document.getElementById('friendList');

const createRoomModal = document.getElementById('createRoomModal');
const createRoomForm = document.getElementById('createRoomForm');

// 로그인 확인·인증 헤더·로그아웃은 js/common/api.js

// ---------------- 내 정보 ----------------

function loadMyInfo() {
    myInfo.textContent = localStorage.getItem('nickname') || '사용자';
}

// ---------------- 방 목록 ----------------

const ROOM_STATUS = {
    WAITING: {text: 'OPEN', stamp: ''},
    PLAYING: {text: 'IN PLAY', stamp: 'blood'},
    FINISHED: {text: 'CLOSED', stamp: 'muted'}
};

function showRoomListMessage(icon, text) {
    const note = document.createElement('div');
    note.className = 'empty-note';
    const big = document.createElement('div');
    big.className = 'big';
    big.textContent = icon;
    note.append(big, text);
    roomListEl.replaceChildren(note);
}

/** 한 줄: 사건 번호 + 방 제목/안내 + 자리(🎩) + 도장(상태) + 입장 */
function createCaseRow(room, index) {
    const playing = room.roomStatus && room.roomStatus !== 'WAITING';
    const full = room.currentPlayers >= room.maxPlayers;
    const status = ROOM_STATUS[room.roomStatus] || ROOM_STATUS.WAITING;

    const row = document.createElement('div');
    row.className = 'case' + (playing ? ' closed' : '');

    const no = document.createElement('div');
    no.className = 'case-no';
    no.append('CASE', Object.assign(document.createElement('strong'), {textContent: String(index + 1).padStart(2, '0')}));

    const info = document.createElement('div');
    const title = document.createElement('div');
    title.className = 'case-title';
    title.textContent = room.roomName;
    title.title = room.roomName;
    const sub = document.createElement('div');
    sub.className = 'case-sub';
    sub.textContent = room.currentPlayers >= MIN_PLAYERS_TO_START
        ? '시작할 수 있어요' : `${MIN_PLAYERS_TO_START}명부터 시작할 수 있어요`;
    info.append(title, sub);

    const pips = document.createElement('div');
    pips.className = 'pips';
    for (let i = 0; i < room.maxPlayers; i++) {
        const pip = document.createElement('span');
        pip.className = 'pip' + (i < room.currentPlayers ? ' on' : '');
        pip.textContent = '●';
        pips.appendChild(pip);
    }
    const count = document.createElement('span');
    count.className = 'pip-count';
    count.textContent = `${room.currentPlayers}/${room.maxPlayers}`;
    pips.appendChild(count);

    const stamp = document.createElement('span');
    stamp.className = 'stamp ' + status.stamp;
    stamp.textContent = status.text;

    const joinBtn = document.createElement('button');
    joinBtn.type = 'button';
    joinBtn.className = 'mafia-btn mafia-btn-blood mafia-btn-small';
    joinBtn.textContent = full ? '만석' : (playing ? '진행 중' : '입장');
    joinBtn.disabled = full || playing;
    joinBtn.addEventListener('click', () => joinRoom(room.roomId));

    row.append(no, info, pips, stamp, joinBtn);
    return row;
}

function renderRoomList(rooms) {
    if (!rooms || rooms.length === 0) {
        showRoomListMessage('🕯️', '접수된 사건이 없습니다. 새 방을 만들어 보세요.');
        return;
    }
    roomListEl.replaceChildren(...rooms.map(createCaseRow));
}

async function fetchRooms() {
    if (!requireLogin()) {
        return;
    }
    try {
        const response = await fetch(ROOMS_API, {method: 'GET', headers: authHeaders()});
        if (response.status === 401) {
            return; // 알림·이동은 config.js 에서 공통 처리
        }
        if (!response.ok) {
            throw new Error('방 목록 조회 실패');
        }
        renderRoomList(await response.json());
    } catch (error) {
        showRoomListMessage('⚠️', '방 목록을 불러오지 못했습니다.');
    }
}

// ---------------- 친구 패널 ----------------
// 조회·갱신은 js/common/friendPanel.js, 여기서는 이 페이지의 모양(클래스)만 정한다

function renderMafiaFriend(friend, statusText) {
    const item = document.createElement('div');
    item.className = 'friend-item';

    const left = document.createElement('div');
    left.className = 'friend-name-area';
    const dot = document.createElement('span');
    dot.className = `friend-status ${friend.status}`;
    const name = document.createElement('span');
    name.className = 'friend-name ' + ({PLAYING: 'playing', OFFLINE: 'offline'}[friend.status] || 'online');
    name.textContent = friend.friendNickname;
    left.append(dot, name);

    const state = document.createElement('span');
    state.className = 'friend-status-text';
    state.textContent = statusText;

    item.append(left, state);
    return item;
}

function startMafiaFriendPanel() {
    startFriendPanel({
        container: friendList,
        renderFriend: renderMafiaFriend,
        emptyHtml: '<div class="friend-loading">등록된 친구가 없습니다.<br>[관리]에서 친구를 추가해보세요.</div>',
        errorHtml: '<div class="friend-loading">친구 목록을 불러오지 못했습니다.</div>'
    });
}

// ---------------- 방 입장·생성 ----------------

async function joinRoom(roomId) {
    if (!requireLogin()) {
        return;
    }
    try {
        const response = await fetch(`${ROOMS_API}/${roomId}/join`, {method: 'POST', headers: authHeaders()});
        if (response.status === 401) {
            return;
        }
        if (!response.ok) {
            alert(await readErrorMessage(response, '방 입장에 실패했습니다.'));
            fetchRooms();
            return;
        }
        window.location.href = `mafiaRoom.html?roomId=${roomId}`;
    } catch (error) {
        alert('방 입장 중 오류가 발생했습니다.');
    }
}

async function createRoom(event) {
    event.preventDefault();

    const roomName = document.getElementById('roomName').value.trim();
    const maxPlayers = Number(document.getElementById('maxPlayers').value);
    if (!roomName) {
        alert('방 제목을 입력해주세요.');
        return;
    }
    if (!requireLogin()) {
        return;
    }

    try {
        // hostUserId 는 보내지 않는다. 서버가 JWT 에서 현재 사용자를 확인한다.
        const response = await fetch(ROOMS_API, {
            method: 'POST',
            headers: authHeaders(true),
            body: JSON.stringify({roomName, maxPlayers})
        });
        if (response.status === 401) {
            return;
        }
        if (!response.ok) {
            alert(await readErrorMessage(response, '방 생성에 실패했습니다.'));
            return;
        }
        const room = await response.json();
        // 서버에서 이미 방장을 참가자로 등록했기 때문에 별도의 joinRoom() 호출은 하지 않는다.
        window.location.href = `mafiaRoom.html?roomId=${room.roomId}`;
    } catch (error) {
        alert('방 생성 중 오류가 발생했습니다.');
    }
}

// ---------------- 시작 ----------------

document.getElementById('refreshBtn').addEventListener('click', fetchRooms);
document.getElementById('createRoomBtn').addEventListener('click', () => createRoomModal.classList.add('show'));
document.getElementById('cancelCreateBtn').addEventListener('click', () => createRoomModal.classList.remove('show'));
createRoomModal.addEventListener('click', event => {
    if (event.target === createRoomModal) {
        createRoomModal.classList.remove('show');
    }
});
createRoomForm.addEventListener('submit', createRoom);
document.getElementById('logoutBtn').addEventListener('click', logout);
document.getElementById('gameMenuBtn').addEventListener('click', () => { window.location.href = 'index.html'; });
document.getElementById('myInfoBtn').addEventListener('click', () => { window.location.href = 'mypage.html?from=mafia'; });
document.getElementById('friendManageBtn').addEventListener('click', () => { window.location.href = 'friend.html?from=mafia'; });

loadMyInfo();
fetchRooms();
startMafiaFriendPanel();
setInterval(fetchRooms, 5000);   // 마피아 로비는 방송이 없어 주기적으로 갱신
