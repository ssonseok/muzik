// 로비에 머무는 사람 부하 (개선 전후 비교용). VU 1명 = 로비를 열어 둔 사람 1명.
//   MODE=poll : 개선 전 화면 - 웹소켓 연결 + 3초마다 GET /api/friends
//   MODE=push : 개선 후 화면 - 웹소켓으로 알림 구독 + 접속 시에만 GET /api/friends
// 두 모드 공통: 한 페이지에 30~60초 머문 뒤 이동(재연결), 10%는 7초간 완전히 나갔다 온다(오프라인 처리 발생)
import http from 'k6/http';
import ws from 'k6/ws';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import { Counter, Rate } from 'k6/metrics';
import { check, sleep } from 'k6';

const VUS = Number(__ENV.VUS || 100);
const PUSH = __ENV.MODE === 'push';
const WS_URL = __ENV.BASE_URL.replace('http', 'ws') + '/ws/websocket';

const stompFailed = new Rate('stomp_connect_failed');
const friendUpdates = new Counter('friend_updates');

export const options = {
    scenarios: {
        lobby: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: [
                { duration: __ENV.RAMP || '30s', target: VUS },
                { duration: __ENV.HOLD || '60s', target: VUS },
            ],
            gracefulRampDown: '0s',
            gracefulStop: '5s',
        },
    },
    summaryTrendStats: ['avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
};

function createToken(userId) {
    const now = Math.floor(Date.now() / 1000);
    const part = value => encoding.b64encode(JSON.stringify(value), 'rawurl');
    const body = `${part({ alg: 'HS256' })}.${part({ sub: `load${userId}`, userId, iat: now, exp: now + 3600 })}`;
    return `${body}.${crypto.hmac('sha256', encoding.b64decode(__ENV.JWT_SECRET), body, 'base64rawurl')}`;
}

let token;

function getFriends() {
    const response = http.get(`${__ENV.BASE_URL}/api/friends`, {
        headers: { Authorization: `Bearer ${token}` }, timeout: '10s',
    });
    check(response, { '200': r => r.status === 200 });
}

export default function () {
    token = token || createToken(__VU);
    let connected = false;

    getFriends();   // 페이지가 열리자마자 1회
    ws.connect(WS_URL, {}, socket => {
        socket.on('open', () => socket.send(`CONNECT\nAuthorization:Bearer ${token}\naccept-version:1.2\nheart-beat:0,0\n\n\0`));
        socket.on('message', message => {
            if (message.startsWith('CONNECTED')) {
                connected = true;
                if (PUSH) {
                    socket.send('SUBSCRIBE\nid:sub-0\ndestination:/user/queue/friends\n\n\0');
                    getFriends();   // 연결 후 1회 더 (화면 코드와 동일)
                }
            } else if (message.startsWith('MESSAGE')) {
                friendUpdates.add(1);
            }
        });
        if (!PUSH) {
            socket.setInterval(getFriends, 3000);
        }
        socket.setTimeout(() => socket.close(), 30000 + Math.random() * 30000);
    });
    stompFailed.add(!connected);
    sleep(Math.random() < 0.1 ? 7 : 1);
}
