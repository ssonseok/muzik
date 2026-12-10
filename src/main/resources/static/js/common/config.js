const SERVER_URL = window.location.origin;
const API_BASE = `${SERVER_URL}/api`;
// 로그인이 필요할 때 이동하는 주소: index.html 이 로그인 화면을 바로 띄운다 (login/signup/gameMenu 는 index.html 안에 끼워 넣는 조각이라 fragments/ 에 있음)
const LOGIN_PAGE_URL = 'index.html?page=login';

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
        window.location.href = LOGIN_PAGE_URL;
    }

    return response;
};

// =====================================================
// 사용자 입력(닉네임, 방 이름, 채팅)을 innerHTML 템플릿에 넣을 때 반드시 거친다 (XSS 방지)
// 가능하면 textContent 를 쓰고, HTML 문자열이 꼭 필요할 때만 사용
// =====================================================
function escapeHtml(value) {
    if (value === null || value === undefined) {
        return '';
    }
    return String(value)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#039;');
}

// =====================================================
// 서버 오류 메시지 읽기
// 서버는 오류를 {"status":409,"code":"CONFLICT","message":"방이 가득 찼습니다."} 형식으로 보낸다
// (GlobalExceptionHandler). 사용자에게는 message 만 보여준다. JSON 이 아니면 본문 그대로.
// =====================================================
async function readErrorMessage(response, fallback = '요청을 처리하지 못했습니다.') {
    const text = await response.text();
    try {
        return JSON.parse(text).message || fallback;
    } catch (e) {
        return text || fallback;
    }
}

// =====================================================
// 접속 상태(Presence) 연결
// 서버는 "웹소켓이 열려 있는지"로 온라인 여부를 판단한다.
// 자체 웹소켓이 없는 페이지(게임 메뉴, 마피아 로비, 친구, 마이페이지)도 온라인으로 보이도록
// 가벼운 STOMP 연결을 하나 열어둔다 (친구 패널이 있는 페이지는 이 연결로 알림을 구독).
// 자체 웹소켓이 있는 페이지(lobby, game, mafiaRoom)는 스크립트 맨 위에서
// window.HAS_OWN_SOCKET = true 로 선언해 중복 연결을 막는다.
// =====================================================

// 이 페이지의 웹소켓이 연결될 때마다(재연결 포함) 실행할 함수 등록 (예: 친구 패널의 알림 구독)
const socketConnectHandlers = [];
let connectedSocketClient = null;

function onSocketConnected(handler) {
    socketConnectHandlers.push(handler);
    if (connectedSocketClient && connectedSocketClient.connected) {
        handler(connectedSocketClient);
    }
}

/** 웹소켓을 여는 쪽(아래 접속 연결, 노래퀴즈 로비)이 연결 성공 시 호출한다 */
function notifySocketConnected(client) {
    connectedSocketClient = client;
    socketConnectHandlers.forEach(handler => handler(client));
}

let presenceClient = null;
let presenceReconnectTimer = null;
let presenceStopped = false;

function loadScript(src) {
    return new Promise((resolve, reject) => {
        const script = document.createElement('script');
        script.src = src;
        script.onload = resolve;
        script.onerror = reject;
        document.head.appendChild(script);
    });
}

async function ensureStompLibs() {
    if (typeof SockJS === 'undefined') {
        await loadScript('https://cdnjs.cloudflare.com/ajax/libs/sockjs-client/1.6.1/sockjs.min.js');
    }
    if (typeof Stomp === 'undefined') {
        await loadScript('https://cdnjs.cloudflare.com/ajax/libs/stomp.js/2.3.3/stomp.min.js');
    }
}

async function startPresenceConnection() {
    if (window.HAS_OWN_SOCKET || presenceClient || !isLoggedIn()) {
        return;
    }
    presenceStopped = false;

    try {
        await ensureStompLibs();
    } catch (e) {
        console.error('접속 상태 연결 라이브러리 로드 실패:', e);
        return;
    }
    if (presenceClient || presenceStopped) {
        return;
    }

    const client = Stomp.over(new SockJS(`${SERVER_URL}/ws`));
    client.debug = null;
    presenceClient = client;

    client.connect(
        { 'Authorization': `Bearer ${localStorage.getItem('accessToken')}` },
        function () { notifySocketConnected(client); },
        function () {
            // 연결 실패·끊김(서버 재시작 등) -> 로그인 상태면 5초 뒤 재연결
            presenceClient = null;
            if (!presenceStopped && isLoggedIn()) {
                clearTimeout(presenceReconnectTimer);
                presenceReconnectTimer = setTimeout(startPresenceConnection, 5000);
            }
        }
    );
}

function stopPresenceConnection() {
    presenceStopped = true;
    clearTimeout(presenceReconnectTimer);
    if (presenceClient) {
        try {
            presenceClient.disconnect();
        } catch (e) {
            // 이미 끊긴 연결
        }
        presenceClient = null;
    }
}

// 페이지 스크립트가 모두 실행된 뒤(HAS_OWN_SOCKET 선언 이후) 시작
window.addEventListener('load', startPresenceConnection);

// 로그아웃 공통 함수: 접속 연결 종료 + 서버 접속 상태 OFFLINE 처리 후 토큰 삭제
async function logoutUser() {
    stopPresenceConnection();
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
