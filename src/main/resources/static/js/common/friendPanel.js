// =====================================================
// 로비 친구 패널 공통 로직 (노래퀴즈·마피아·라이어 로비)
// 목록은 처음(과 웹소켓 재연결 때) 한 번 조회하고, 그 뒤에는 서버가 보내는 변경 알림
// (/user/queue/friends)만 반영한다. 3초 폴링을 없앤 이유는 docs/load-test.md
// 한 줄 모양(색, 클래스)은 페이지가 renderFriend 로 정한다.
// =====================================================

/** 친구 상태 코드(서버 UserOnlineStatus) -> 화면 표시 문구 */
const FRIEND_STATUS_TEXT = {
    ONLINE: '온라인',
    IN_ROOM: '방 입장',
    PLAYING: '게임 중',
    OFFLINE: '오프라인'
};

// 폴링이 하던 로그인 토큰 연장(X-New-Token)을 대신하고, 놓친 알림이 있어도 언젠가는 맞춰지게 하는 느린 재조회
const FRIEND_RESYNC_MS = 10 * 60 * 1000;

function friendStatusText(status) {
    return FRIEND_STATUS_TEXT[status] || FRIEND_STATUS_TEXT.OFFLINE;
}

/**
 * 친구 패널을 시작한다 (즉시 1회 조회 + 변경 알림 반영).
 *
 * @param container    친구 목록을 그릴 요소 (없으면 아무것도 하지 않음)
 * @param renderFriend (friend, statusText) => HTMLElement  친구 한 줄
 * @param emptyHtml    친구가 없을 때 표시할 HTML
 * @param errorHtml    조회 실패 시 표시할 HTML
 */
function startFriendPanel({container, renderFriend, emptyHtml, errorHtml}) {
    if (!container) {
        return;
    }

    let friends = [];

    function render() {
        if (friends.length === 0) {
            container.innerHTML = emptyHtml;
            return;
        }
        container.replaceChildren(...friends.map(friend => renderFriend(friend, friendStatusText(friend.status))));
    }

    async function refresh() {
        if (!localStorage.getItem('userId')) {
            return;
        }
        try {
            const response = await fetch(`${API_BASE}/friends`, {
                method: 'GET',
                headers: authHeaders()
            });
            if (!response.ok) {
                throw new Error('친구 목록 조회 실패');
            }
            friends = await response.json() || [];
            render();
        } catch (error) {
            console.error('친구 목록 불러오기 실패:', error);
            container.innerHTML = errorHtml;
        }
    }

    function handleUpdate(update) {
        const friend = friends.find(f => f.friendUserId === update.friendUserId);
        if (update.type === 'STATUS' && friend) {
            friend.status = update.status;
            render();
        } else {
            refresh();   // 친구가 새로 생겼거나 아직 모르는 친구의 알림
        }
    }

    refresh();
    onSocketConnected(client => {
        client.subscribe('/user/queue/friends', message => handleUpdate(JSON.parse(message.body)));
        refresh();   // 연결되기 전(끊겨 있던 동안) 놓친 변경 반영
    });
    setInterval(refresh, FRIEND_RESYNC_MS);
}
