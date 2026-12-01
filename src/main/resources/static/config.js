//const SERVER_URL = 'https://port-0-muzik-mssmiyt9653e0177.sel3.cloudtype.app';
const SERVER_URL = window.location.origin;
const API_BASE = `${SERVER_URL}/api`;

// =====================================================
// JWT 인증 공통 처리 (모든 페이지가 이 파일을 먼저 로드함)
//  1) 페이지 진입 시 만료된 토큰은 삭제 -> "며칠 뒤에도 로그인 상태" 방지
//  2) 서버가 X-New-Token 헤더로 재발급한 토큰을 자동 저장 (슬라이딩 만료)
//  3) 요청마다 최신 토큰을 사용 (페이지 로드 시 변수에 담아둔 옛 토큰 대체)
//  4) 401 응답 시 공통으로 로그아웃 처리 후 첫 화면으로 이동
// =====================================================

const AUTH_KEYS = ['accessToken', 'refreshToken', 'userId', 'nickname'];

function getTokenExpiry(token) {
    try {
        const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
        return JSON.parse(atob(payload)).exp * 1000;
    } catch (e) {
        return 0;
    }
}

function isLoggedIn() {
    const token = localStorage.getItem('accessToken');
    return !!token && getTokenExpiry(token) > Date.now();
}

function clearAuth() {
    AUTH_KEYS.forEach(key => localStorage.removeItem(key));
}

// 1) 만료된 토큰 정리
if (localStorage.getItem('accessToken') && !isLoggedIn()) {
    clearAuth();
}

const originalFetch = window.fetch.bind(window);
let authExpiredHandled = false;

window.fetch = async function (input, init) {
    // 3) Authorization 헤더가 있는 요청은 항상 최신 토큰으로 교체
    const latestToken = localStorage.getItem('accessToken');
    if (latestToken && init && init.headers) {
        const headers = new Headers(init.headers);
        if (headers.has('Authorization')) {
            headers.set('Authorization', `Bearer ${latestToken}`);
            init = { ...init, headers };
        }
    }

    const response = await originalFetch(input, init);

    // 2) 재발급된 토큰 저장
    const newToken = response.headers.get('X-New-Token');
    if (newToken) {
        localStorage.setItem('accessToken', newToken);
    }

    // 4) 인증 만료 공통 처리 (여러 요청이 동시에 401을 받아도 한 번만)
    if (response.status === 401 && !authExpiredHandled) {
        authExpiredHandled = true;
        clearAuth();
        alert('로그인이 만료되었습니다. 다시 로그인해주세요.');
        window.location.href = 'index.html';
    }

    return response;
};

// 로그아웃 공통 함수: 서버 접속 상태 OFFLINE 처리 후 토큰 삭제
async function logoutUser() {
    const token = localStorage.getItem('accessToken');
    if (token) {
        try {
            await originalFetch(`${API_BASE}/users/logout`, {
                method: 'POST',
                headers: { 'Authorization': `Bearer ${token}` }
            });
        } catch (e) {
            console.error('로그아웃 요청 실패:', e);
        }
    }
    clearAuth();
}
