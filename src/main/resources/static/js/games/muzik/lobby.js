// 노래 퀴즈 로비 - 방 목록(플레이리스트), 방 만들기, 입장, 친구 패널

// 이 페이지는 자체 웹소켓이 있어 config.js 의 접속 연결을 생략
window.HAS_OWN_SOCKET = true;

const ROOMS_API = `${API_BASE}/rooms`;

const roomListEl = document.getElementById('roomList');
const createRoomModal = document.getElementById('createRoomModal');
const createRoomForm = document.getElementById('createRoomForm');

let stompClient = null;
let lobbyReconnectTimer = null;

// ---------------- 방 목록 ----------------

const ROOM_STATUS_TEXT = {WAITING: '대기 중', PLAYING: '게임 중', END: '종료'};

function showRoomListMessage(icon, text) {
    const note = document.createElement('div');
    note.className = 'empty-note';
    const big = document.createElement('div');
    big.className = 'big';
    big.textContent = icon;
    note.append(big, text);
    roomListEl.replaceChildren(note);
}

/** 한 줄: LP + 방 제목/장르/문제 수 + 자리(점) + 상태 + 입장 */
function createRoomRow(room) {
    const full = room.currentPlayers >= room.maxPlayers;
    const playing = room.roomStatus !== 'WAITING';

    const row = document.createElement('div');
    row.className = 'track' + (playing ? ' playing' : '');

    const disc = document.createElement('div');
    disc.className = 'disc';

    const info = document.createElement('div');
    const name = document.createElement('div');
    name.className = 'track-name';
    name.textContent = room.roomName;
    name.title = room.roomName;
    const meta = document.createElement('div');
    meta.className = 'track-meta';
    const genre = document.createElement('span');
    genre.className = 'mz-badge';
    genre.textContent = room.genre || '전체';
    const count = document.createElement('span');
    count.className = 'mz-badge muted';
    count.textContent = `🎵 ${room.musicCount}문제`;
    meta.append(genre, count);
    info.append(name, meta);

    const seats = document.createElement('div');
    seats.className = 'seats';
    for (let i = 0; i < room.maxPlayers; i++) {
        const seat = document.createElement('span');
        seat.className = 'seat' + (i < room.currentPlayers ? ' on' : '');
        seats.appendChild(seat);
    }
    const seatCount = document.createElement('span');
    seatCount.className = 'seat-count';
    seatCount.textContent = `${room.currentPlayers}/${room.maxPlayers}`;
    seats.appendChild(seatCount);

    const status = document.createElement('span');
    status.className = 'mz-badge status ' + (playing ? 'pink' : 'green');
    status.textContent = ROOM_STATUS_TEXT[room.roomStatus] || '대기 중';

    const joinBtn = document.createElement('button');
    joinBtn.type = 'button';
    joinBtn.className = 'mz-btn pink small';
    joinBtn.textContent = full ? '가득 참' : (playing ? '진행 중' : '입장');
    joinBtn.disabled = full || playing;
    joinBtn.addEventListener('click', () => enterRoom(room.roomId));

    row.append(disc, info, seats, status, joinBtn);
    return row;
}

function renderRoomList(rooms) {
    if (!rooms || rooms.length === 0) {
        showRoomListMessage('🎶', '아직 열린 방이 없어요. 첫 방을 만들어 보세요!');
        return;
    }
    roomListEl.replaceChildren(...rooms.map(createRoomRow));
}

async function fetchRooms() {
    try {
        const response = await fetch(ROOMS_API, {method: 'GET', headers: authHeaders()});
        // 401(인증 만료)은 config.js 에서 공통 처리
        if (response.ok) {
            renderRoomList(await response.json());
        }
    } catch (error) {
        showRoomListMessage('⚠️', '방 목록을 불러오지 못했어요.');
    }
}

// ---------------- 방 만들기·입장 ----------------

async function createRoom(event) {
    event.preventDefault();

    const createData = {
        roomName: document.getElementById('roomName').value,
        maxPlayers: parseInt(document.getElementById('maxPlayers').value),
        password: document.getElementById('password').value,
        genre: document.getElementById('genre').value,
        musicCount: parseInt(document.getElementById('musicCount').value),
        startYear: parseInt(document.getElementById('startYear').value),
        endYear: parseInt(document.getElementById('endYear').value)
    };

    try {
        const response = await fetch(ROOMS_API, {
            method: 'POST',
            headers: authHeaders(true),
            body: JSON.stringify(createData)
        });
        if (response.ok) {
            const room = await response.json();
            window.location.href = `game.html?roomId=${room.roomId}`;
        } else {
            alert('방 생성 실패: ' + await readErrorMessage(response));
        }
    } catch (error) {
        alert('방 생성 중 오류가 발생했습니다.');
    }
}

async function enterRoom(roomId) {
    try {
        const response = await fetch(`${ROOMS_API}/${roomId}/enter`, {method: 'POST', headers: authHeaders()});
        if (response.ok) {
            window.location.href = `game.html?roomId=${roomId}`;
        } else {
            alert('입장 실패: ' + await readErrorMessage(response));
            fetchRooms();
        }
    } catch (error) {
        alert('입장 중 오류가 발생했습니다.');
    }
}

// ---------------- 친구 패널 ----------------
// 조회·갱신은 js/common/friendPanel.js, 여기서는 이 페이지의 모양만 정한다 (색은 muzik.css 의 .led/.name 클래스)

function renderLobbyFriend(friend, statusText) {
    const item = document.createElement('div');
    item.className = 'friend-item';

    const who = document.createElement('div');
    who.className = 'friend-who';
    const led = document.createElement('span');
    led.className = `led ${friend.status}`;
    const name = document.createElement('span');
    name.className = `name ${friend.status}`;
    name.textContent = friend.friendNickname;
    who.append(led, name);

    const state = document.createElement('span');
    state.className = 'friend-state';
    state.textContent = statusText;

    item.append(who, state);
    return item;
}

function startLobbyFriendPanel() {
    startFriendPanel({
        container: document.getElementById('friendList'),
        renderFriend: renderLobbyFriend,
        emptyHtml: '<div class="friend-note">등록된 친구가 없습니다.<br>[관리]에서 친구를 추가해보세요!</div>',
        errorHtml: '<div class="friend-note error">목록을 불러오지 못했습니다.</div>'
    });
}

// ---------------- 로비 웹소켓 (방 목록 실시간 갱신) ----------------

function connectLobbySocket() {
    const socket = new SockJS(`${SERVER_URL}/ws`);
    stompClient = Stomp.over(socket);
    stompClient.debug = null;

    stompClient.connect(stompHeaders(), function () {
        stompClient.subscribe('/topic/lobby', function (message) {
            renderRoomList(JSON.parse(message.body));
        });
        notifySocketConnected(stompClient);   // 친구 패널 알림 구독
    }, function () {
        // 끊기면 5초 뒤 재연결 (그동안 바뀐 방 목록도 다시 조회)
        clearTimeout(lobbyReconnectTimer);
        lobbyReconnectTimer = setTimeout(() => {
            if (isLoggedIn()) {
                fetchRooms();
                connectLobbySocket();
            }
        }, 5000);
    });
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
document.getElementById('gameMenuBtn').addEventListener('click', () => { window.location.href = 'index.html'; });
document.getElementById('myInfoBtn').addEventListener('click', () => { window.location.href = 'mypage.html'; });
document.getElementById('friendManageBtn').addEventListener('click', () => { window.location.href = 'friend.html'; });
document.getElementById('logoutBtn').addEventListener('click', logout);

// 로그인 확인·인증 헤더·로그아웃은 js/common/api.js
if (requireLogin()) {
    document.getElementById('myInfo').textContent = localStorage.getItem('nickname') || '';
    fetchRooms();
    connectLobbySocket();
    startLobbyFriendPanel();
}
