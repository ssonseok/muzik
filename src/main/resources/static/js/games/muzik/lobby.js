// 이 페이지는 자체 웹소켓이 있어 config.js 의 접속 연결을 생략
window.HAS_OWN_SOCKET = true;

const ROOMS_API = `${API_BASE}/rooms`;

// 로그인 확인·인증 헤더·로그아웃은 js/common/api.js
if (requireLogin()) {
    const myInfoElem = document.getElementById('myInfo');
    if (myInfoElem) myInfoElem.innerText = localStorage.getItem('nickname');
}

let stompClient = null;

window.onload = function() {
    fetchRooms();
    connectLobbySocket();
    startLobbyFriendPanel();
};

// 방 목록 불러오기 (GET)
async function fetchRooms() {
    try {
        const response = await fetch(ROOMS_API, {
            method: 'GET',
            headers: authHeaders()
        });

        // 401(인증 만료)은 config.js 에서 공통 처리
        if (response.ok) {
            const rooms = await response.json();
            renderRoomList(rooms);
        }
    } catch (error) {
        console.error("방 목록 불러오기 실패:", error);
    }
}

// 방 목록 HTML 테이블 렌더링
function renderRoomList(rooms) {
    const tbody = document.getElementById('roomListTable');
    if (!tbody) return;
    tbody.innerHTML = '';

    if (!rooms || rooms.length === 0) {
        tbody.innerHTML = '<tr><td colspan="6">생성된 방이 없습니다. 방을 만들어보세요!</td></tr>';
        return;
    }

    rooms.forEach(room => {
        const tr = document.createElement('tr');

        tr.innerHTML = `
            <td>#${room.roomId}</td>
            <td style="font-weight: 600; text-align: left; padding-left: 20px;">${escapeHtml(room.roomName)}</td>
            <td><span class="genre-badge">${escapeHtml(room.genre || '전체')}</span></td>
            <td><b style="color:#00F2FE;">${room.currentPlayers}</b> / ${room.maxPlayers}</td>
            <td style="color: ${room.roomStatus === 'WAITING' ? '#00FF87' : '#FF007F'};">${room.roomStatus || 'WAITING'}</td>
            <td>
                <button class="neon-btn neon-btn-pink" style="padding: 6px 14px; font-size: 13px;" onclick="enterRoom(${room.roomId})">입장</button>
            </td>
        `;

        tbody.appendChild(tr);
    });
}

// 방 생성 요청 (POST)
const createRoomForm = document.getElementById('createRoomForm');
if (createRoomForm) {
    createRoomForm.addEventListener('submit', async (e) => {
        e.preventDefault();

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
                const roomResponse = await response.json();
                alert(`방이 생성되었습니다!`);
                window.location.href = `game.html?roomId=${roomResponse.roomId}`;
            } else {
                const errorMsg = await readErrorMessage(response);
                alert("방 생성 실패: " + errorMsg);
            }

        } catch (error) {
            console.error("방 생성 에러:", error);
        }
    });
}

// 방 입장 요청 (POST)
async function enterRoom(roomId) {
    try {
        const response = await fetch(`${ROOMS_API}/${roomId}/enter`, {
            method: 'POST',
            headers: authHeaders()
        });

        if (response.ok) {
            window.location.href = `game.html?roomId=${roomId}`;
        } else {
            const errorMsg = await readErrorMessage(response);
            alert("입장 실패: " + errorMsg);
        }

    } catch (error) {
        console.error("입장 에러:", error);
    }
}

// 친구 패널: 조회·갱신은 js/common/friendPanel.js, 여기서는 이 페이지의 모양(색)만 정한다
const LOBBY_FRIEND_COLORS = {
    ONLINE:  {dot: '#2ecc71', name: 'color: #FFF; font-weight: 600;'},
    IN_ROOM: {dot: '#f39c12', name: 'color: #FFF; font-weight: 600;'},
    PLAYING: {dot: '#e74c3c', name: 'color: #FF007F; font-weight: 600;'},
    OFFLINE: {dot: '#777',    name: 'color: #777;'}
};

function renderLobbyFriend(friend, statusText) {
    const colors = LOBBY_FRIEND_COLORS[friend.status] || LOBBY_FRIEND_COLORS.OFFLINE;

    const item = document.createElement('div');
    item.className = 'friend-item';
    item.style.cssText = 'display: flex; align-items: center; justify-content: space-between; padding: 10px 12px; border-bottom: 1px solid rgba(255, 255, 255, 0.05);';
    item.innerHTML = `
        <div style="display: flex; align-items: center; gap: 10px;">
            <span style="width: 8px; height: 8px; border-radius: 50%; background-color: ${colors.dot}; display: inline-block;"></span>
            <span style="${colors.name}">${escapeHtml(friend.friendNickname)}</span>
        </div>
        <span style="font-size: 11px; color: ${colors.dot}; font-weight: 500;">${statusText}</span>
    `;
    return item;
}

function startLobbyFriendPanel() {
    startFriendPanel({
        container: document.getElementById('friendList'),
        renderFriend: renderLobbyFriend,
        emptyHtml: '<div style="color: #888; font-size: 13px; text-align: center; padding: 20px 0;">등록된 친구가 없습니다.<br>상단 [관리]에서 친구를 추가해보세요!</div>',
        errorHtml: '<div style="color: #FF007F; font-size: 12px; text-align: center; padding: 15px 0;">목록을 불러오지 못했습니다.</div>'
    });
}

// 로비 웹소켓 연결
function connectLobbySocket() {
    const socket = new SockJS(`${SERVER_URL}/ws`);
    stompClient = Stomp.over(socket);
    stompClient.debug = null;

    stompClient.connect(stompHeaders(), function (frame) {
        stompClient.subscribe('/topic/lobby', function (message) {
            const updatedRooms = JSON.parse(message.body);
            renderRoomList(updatedRooms);
        });
    }, function(error) {
        console.error("로비 웹소켓 연결 에러:", error);
    });
}