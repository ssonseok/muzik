// 친구 관리: 친구 요청 보내기, 받은 요청 수락, 친구 목록. 모양은 테마(pageTheme.js)가 정하고 여기서는 클래스만 쓴다.

const friendTableBodies = {
    received: document.getElementById('receivedRequestTable'),
    friends: document.getElementById('friendListTable')
};

const FRIEND_STATUS_TEXT = {
    ONLINE: '온라인',
    OFFLINE: '오프라인',
    IN_ROOM: '방 입장',
    PLAYING: '게임 중'
};

/** 표에 안내 한 줄만 보여 준다 (비어 있음, 불러오기 실패) */
function showTableMessage(tbody, message) {
    const row = document.createElement('tr');
    const cell = document.createElement('td');
    cell.colSpan = 2;
    cell.className = 'empty';
    cell.textContent = message;
    row.appendChild(cell);
    tbody.replaceChildren(row);
}

function createCell(content, className) {
    const cell = document.createElement('td');
    if (className) {
        cell.className = className;
    }
    if (content instanceof Node) {
        cell.appendChild(content);
    } else {
        cell.textContent = content;
    }
    return cell;
}

function createBold(text) {
    const bold = document.createElement('b');
    bold.textContent = text;
    return bold;
}

// ---------------- 요청 보내기 ----------------

async function sendFriendRequest(event) {
    event.preventDefault();
    const input = document.getElementById('targetNickname');
    const targetNickname = input.value.trim();
    if (!targetNickname) {
        alert('상대방 닉네임을 입력하세요.');
        return;
    }
    try {
        const response = await fetch(`${SERVER_URL}/api/friends/request`, {
            method: 'POST',
            headers: authHeaders(true),
            body: JSON.stringify({targetNickname})
        });
        const message = response.ok ? await response.text() : await readErrorMessage(response);
        if (!response.ok) {
            throw new Error(message || '친구 요청 실패');
        }
        alert(message);
        input.value = '';
        fetchReceivedRequests();
    } catch (error) {
        alert(error.message);
    }
}

// ---------------- 받은 요청 ----------------

async function fetchReceivedRequests() {
    try {
        const response = await fetch(`${SERVER_URL}/api/friends/requests/received`, {headers: authHeaders()});
        if (!response.ok) {
            throw new Error('받은 요청 목록 조회 실패');
        }
        const requests = await response.json();
        if (!requests || requests.length === 0) {
            showTableMessage(friendTableBodies.received, '받은 친구 요청이 없습니다.');
            return;
        }
        friendTableBodies.received.replaceChildren(...requests.map(createRequestRow));
    } catch (error) {
        showTableMessage(friendTableBodies.received, '목록 로드 실패');
    }
}

function createRequestRow(request) {
    const row = document.createElement('tr');

    const who = document.createElement('span');
    who.append(createBold(request.requesterNickname), '님의 친구 요청');

    const acceptBtn = document.createElement('button');
    acceptBtn.type = 'button';
    acceptBtn.className = 'tp-btn primary small';
    acceptBtn.textContent = '✅ 수락';
    acceptBtn.addEventListener('click', () => acceptFriendRequest(request.friendshipId));

    row.append(createCell(who), createCell(acceptBtn, 'right'));
    return row;
}

async function acceptFriendRequest(friendshipId) {
    try {
        const response = await fetch(`${SERVER_URL}/api/friends/accept/${friendshipId}`, {
            method: 'PATCH',
            headers: authHeaders()
        });
        const message = response.ok ? await response.text() : await readErrorMessage(response);
        if (!response.ok) {
            throw new Error(message || '수락 실패');
        }
        alert('친구 요청을 수락했습니다!');
        fetchReceivedRequests();
        fetchFriendList();
    } catch (error) {
        alert(error.message);
    }
}

// ---------------- 친구 목록 ----------------

async function fetchFriendList() {
    try {
        const response = await fetch(`${SERVER_URL}/api/friends`, {headers: authHeaders()});
        if (!response.ok) {
            throw new Error('친구 목록 조회 실패');
        }
        const friends = await response.json();
        if (!friends || friends.length === 0) {
            showTableMessage(friendTableBodies.friends, '등록된 친구가 없습니다.');
            return;
        }
        friendTableBodies.friends.replaceChildren(...friends.map(createFriendRow));
    } catch (error) {
        showTableMessage(friendTableBodies.friends, '목록 로드 실패');
    }
}

function createFriendRow(friend) {
    const row = document.createElement('tr');

    const name = document.createElement('span');
    const dot = document.createElement('span');
    dot.className = `status-dot ${friend.status}`;
    name.append(dot, createBold(friend.friendNickname));

    row.append(createCell(name), createCell(FRIEND_STATUS_TEXT[friend.status] || friend.status, 'right'));
    return row;
}

// ---------------- 시작 ----------------

document.getElementById('logoTitle').textContent = PAGE_THEME.title;
document.title = `친구 관리 - ${PAGE_THEME.title}`;
document.getElementById('backLobbyBtn').addEventListener('click', () => {
    window.location.href = PAGE_THEME.lobby;
});
document.getElementById('requestForm').addEventListener('submit', sendFriendRequest);
document.getElementById('refreshRequestsBtn').addEventListener('click', fetchReceivedRequests);
document.getElementById('refreshFriendsBtn').addEventListener('click', fetchFriendList);

if (requireLogin()) {
    document.getElementById('myInfo').textContent = `${localStorage.getItem('nickname')}님 환영합니다!`;
    fetchReceivedRequests();
    fetchFriendList();
}
