// =====================================================
// 공통 API·인증 도우미 (config.js 다음, 페이지 스크립트 이전에 로드)
// 페이지마다 따로 만들던 Authorization 헤더 조립, 로그인 확인, 로그아웃을 여기 한 곳에서 처리한다.
// =====================================================

/** 인증이 필요한 요청의 헤더. 토큰은 호출 시점의 최신 값(슬라이딩 재발급 반영). json=true 면 Content-Type 포함 */
function authHeaders(json = false) {
    const headers = {
        'Authorization': `Bearer ${localStorage.getItem('accessToken')}`
    };
    if (json) {
        headers['Content-Type'] = 'application/json';
    }
    return headers;
}

/** STOMP 연결(CONNECT) 헤더 */
function stompHeaders() {
    return { 'Authorization': `Bearer ${localStorage.getItem('accessToken')}` };
}

/**
 * 로그인 확인. 로그인 상태가 아니면 안내 후 로그인 화면으로 보내고 false 를 반환한다.
 * 사용: if (requireLogin()) { ...페이지 초기화... }
 */
function requireLogin(message = '로그인이 필요합니다.') {
    if (isLoggedIn() && localStorage.getItem('userId')) {
        return true;
    }
    alert(message);
    window.location.href = LOGIN_PAGE_URL;
    return false;
}

/** 로그아웃(서버에 접속 해제 알림 + 토큰 삭제) 후 메인으로 이동. HTML 의 onclick="logout()" 도 이 함수를 쓴다 */
async function logout() {
    await logoutUser();
    window.location.href = 'index.html';
}
