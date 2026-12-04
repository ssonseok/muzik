// 라이어 로비 - 방 목록, 방 만들기(모드 선택), 입장, 친구 패널

const ROOMS_API = `${API_BASE}/liar/rooms`;
const ROOM_PAGE = 'liarRoom.html';

/** 서버 LiarMode 의 최소 인원 (방 만들기 화면에서 정원 선택지를 걸러내는 용도. 최종 검사는 서버가 한다) */
const MODE_MIN_PLAYERS = {NORMAL: 3, FOOL: 3, SPY: 5};
const MAX_PLAYERS = 8;

const roomListEl = document.getElementById('roomList');
const createRoomModal = document.getElementById('createRoomModal');
const createRoomForm = document.getElementById('createRoomForm');
const maxPlayersSelect = document.getElementById('maxPlayers');
const rulesModal = document.getElementById('rulesModal');
const categorySelect = document.getElementById('category');

// ---------------- 방 목록 ----------------

function createRoomCard(room) {
    const card = document.createElement('div');
    card.className = 'toy-card room-card';

    const info = document.createElement('div');
    const name = document.createElement('div');
    name.className = 'name';
    name.textContent = room.roomName;

    const meta = document.createElement('div');
    meta.className = 'meta';
    const badge = document.createElement('span');
    badge.className = `mode-badge ${room.mode}`;
    badge.textContent = room.modeName;
    const categoryBadge = document.createElement('span');
    categoryBadge.className = 'mode-badge category-badge';
    categoryBadge.textContent = `📂 ${room.categoryName}`;
    meta.append(badge, ' ', categoryBadge, ` 👥 ${room.currentPlayers} / ${room.maxPlayers}명`);
    info.append(name, meta);

    const joinBtn = document.createElement('button');
    joinBtn.type = 'button';
    joinBtn.className = 'toy-btn blue';
    joinBtn.textContent = room.currentPlayers >= room.maxPlayers ? '가득 참' : '입장';
    joinBtn.disabled = room.currentPlayers >= room.maxPlayers;
    joinBtn.addEventListener('click', () => joinRoom(room.roomId));

    card.append(info, joinBtn);
    return card;
}

function showRoomListMessage(text) {
    const note = document.createElement('div');
    note.className = 'toy-card empty-note';
    note.textContent = text;
    roomListEl.replaceChildren(note);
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
        const rooms = await response.json();
        if (rooms.length === 0) {
            showRoomListMessage('아직 방이 없어요. 첫 방을 만들어 보세요! 🎈');
            return;
        }
        roomListEl.replaceChildren(...rooms.map(createRoomCard));
    } catch (error) {
        showRoomListMessage('방 목록을 불러오지 못했어요.');
    }
}

// ---------------- 카테고리 선택지 ----------------

/** 방 만들기 화면의 카테고리 목록 (첫 항목은 "랜덤"). 불러오지 못하면 랜덤만 선택할 수 있다 */
async function loadCategories() {
    try {
        const response = await fetch(`${ROOMS_API}/categories`, {method: 'GET', headers: authHeaders()});
        if (!response.ok) {
            return;
        }
        const categories = await response.json();
        categories.forEach(name => {
            const option = document.createElement('option');
            option.value = name;
            option.textContent = `📂 ${name}`;
            categorySelect.appendChild(option);
        });
    } catch (error) {
        // 랜덤 선택지만 남는다
    }
}

// ---------------- 입장·생성 ----------------

async function joinRoom(roomId) {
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
        window.location.href = `${ROOM_PAGE}?roomId=${roomId}`;
    } catch (error) {
        alert('방 입장 중 오류가 발생했습니다.');
    }
}

function selectedMode() {
    return createRoomForm.querySelector('input[name="mode"]:checked').value;
}

/** 모드의 최소 인원 이상만 정원으로 고를 수 있게 (스파이 모드: 5명~) */
function renderMaxPlayerOptions() {
    const previous = Number(maxPlayersSelect.value) || 0;
    const min = MODE_MIN_PLAYERS[selectedMode()];
    maxPlayersSelect.replaceChildren();
    for (let count = min; count <= MAX_PLAYERS; count++) {
        const option = document.createElement('option');
        option.value = count;
        option.textContent = `${count}명`;
        maxPlayersSelect.appendChild(option);
    }
    maxPlayersSelect.value = String(Math.max(previous, min) <= MAX_PLAYERS ? Math.max(previous, min) : MAX_PLAYERS);
}

async function createRoom(event) {
    event.preventDefault();

    const roomName = document.getElementById('roomName').value.trim();
    if (!roomName) {
        alert('방 제목을 입력해주세요.');
        return;
    }

    try {
        const response = await fetch(ROOMS_API, {
            method: 'POST',
            headers: authHeaders(true),
            body: JSON.stringify({
                roomName,
                maxPlayers: Number(maxPlayersSelect.value),
                mode: selectedMode(),
                category: categorySelect.value || null
            })
        });
        if (response.status === 401) {
            return;
        }
        if (!response.ok) {
            alert(await readErrorMessage(response, '방 생성에 실패했습니다.'));
            return;
        }
        const room = await response.json();
        // 방장은 서버가 이미 참가자로 등록했다 (별도 입장 호출 없음)
        window.location.href = `${ROOM_PAGE}?roomId=${room.roomId}`;
    } catch (error) {
        alert('방 생성 중 오류가 발생했습니다.');
    }
}

// ---------------- 친구 패널 ----------------

const FRIEND_DOT = {ONLINE: '#6bcb77', IN_ROOM: '#ffd23f', PLAYING: '#ef476f', OFFLINE: '#b8b2a2'};

function renderLiarFriend(friend, statusText) {
    const item = document.createElement('div');
    item.className = 'friend-item';

    const left = document.createElement('span');
    const dot = document.createElement('span');
    dot.className = 'friend-dot';
    dot.style.backgroundColor = FRIEND_DOT[friend.status] || FRIEND_DOT.OFFLINE;
    left.append(dot, friend.friendNickname);

    const status = document.createElement('span');
    status.textContent = statusText;
    item.append(left, status);
    return item;
}

function startLiarFriendPanel() {
    const message = text => `<div class="friend-loading">${text}</div>`;
    startFriendPanel({
        container: document.getElementById('friendList'),
        renderFriend: renderLiarFriend,
        emptyHtml: message('등록된 친구가 없어요.<br>[관리]에서 친구를 추가해보세요.'),
        errorHtml: message('친구 목록을 불러오지 못했어요.')
    });
}

// ---------------- 시작 ----------------

function openModal(modal) {
    modal.classList.add('show');
}

function closeModal(modal) {
    modal.classList.remove('show');
}

document.getElementById('refreshBtn').addEventListener('click', fetchRooms);
document.getElementById('logoutBtn').addEventListener('click', logout);
document.getElementById('createRoomBtn').addEventListener('click', () => {
    renderMaxPlayerOptions();
    openModal(createRoomModal);
});
document.getElementById('cancelCreateBtn').addEventListener('click', () => closeModal(createRoomModal));
document.getElementById('rulesBtn').addEventListener('click', () => openModal(rulesModal));
document.getElementById('closeRulesBtn').addEventListener('click', () => closeModal(rulesModal));
createRoomForm.addEventListener('submit', createRoom);
createRoomForm.querySelectorAll('input[name="mode"]').forEach(radio => radio.addEventListener('change', renderMaxPlayerOptions));
[createRoomModal, rulesModal].forEach(modal => modal.addEventListener('click', event => {
    if (event.target === modal) {
        closeModal(modal);
    }
}));

if (requireLogin()) {
    document.getElementById('myInfo').textContent = localStorage.getItem('nickname') || '사용자';
    renderMaxPlayerOptions();
    loadCategories();
    fetchRooms();
    startLiarFriendPanel();
    setInterval(fetchRooms, 5000);   // 로비 목록은 방송이 없어 주기적으로 갱신
}
