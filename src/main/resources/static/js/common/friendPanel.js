// =====================================================
// 로비 친구 패널 공통 로직 (노래퀴즈 로비 / 마피아 로비)
// 목록 조회, 빈 목록·오류 표시, 주기적 갱신은 여기서 처리하고
// 한 줄 모양(색, 클래스)은 페이지가 renderFriend 로 정한다.
// =====================================================

/** 친구 상태 코드(서버 UserOnlineStatus) -> 화면 표시 문구 */
const FRIEND_STATUS_TEXT = {
    ONLINE: '온라인',
    IN_ROOM: '방 입장',
    PLAYING: '게임 중',
    OFFLINE: '오프라인'
};

function friendStatusText(status) {
    return FRIEND_STATUS_TEXT[status] || FRIEND_STATUS_TEXT.OFFLINE;
}

/**
 * 친구 패널을 시작한다 (즉시 1회 조회 + 주기적 갱신).
 *
 * @param container    친구 목록을 그릴 요소 (없으면 아무것도 하지 않음)
 * @param renderFriend (friend, statusText) => HTMLElement  친구 한 줄
 * @param emptyHtml    친구가 없을 때 표시할 HTML
 * @param errorHtml    조회 실패 시 표시할 HTML
 * @param intervalMs   갱신 주기 (기본 3초)
 * @returns 갱신 중지 함수
 */
function startFriendPanel({container, renderFriend, emptyHtml, errorHtml, intervalMs = 3000}) {
    if (!container) {
        return () => {};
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
            const friends = await response.json();

            container.innerHTML = '';
            if (!friends || friends.length === 0) {
                container.innerHTML = emptyHtml;
                return;
            }
            friends.forEach(friend => {
                container.appendChild(renderFriend(friend, friendStatusText(friend.status)));
            });
        } catch (error) {
            console.error('친구 목록 불러오기 실패:', error);
            container.innerHTML = errorHtml;
        }
    }

    refresh();
    const timer = setInterval(refresh, intervalMs);
    return () => clearInterval(timer);
}
