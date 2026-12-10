// 친구 패널 폴링 부하: 가상 사용자(VU) 1명 = 로비를 열어 둔 사람 1명 (3초마다 GET /api/friends)
// 실행 예: k6 run -e VUS=1000 -e BASE_URL=http://app:8080 -e JWT_SECRET=... friends-polling.js
// 로그인(BCrypt)은 측정 대상이 아니므로 테스트 서버의 비밀키로 토큰을 직접 만든다.
import http from 'k6/http';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import { check, sleep } from 'k6';

const VUS = Number(__ENV.VUS || 100);
const POLL_SECONDS = 3;

export const options = {
    scenarios: {
        lobby: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: [
                { duration: '15s', target: VUS },               // 서서히 접속
                { duration: __ENV.HOLD || '45s', target: VUS }, // 유지
            ],
            gracefulRampDown: '5s',
            gracefulStop: '10s',
        },
    },
    summaryTrendStats: ['avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
};

function createToken(userId) {
    const now = Math.floor(Date.now() / 1000);
    const part = value => encoding.b64encode(JSON.stringify(value), 'rawurl');
    const body = `${part({ alg: 'HS256' })}.${part({ sub: `load${userId}`, userId, iat: now, exp: now + 3600 })}`;
    const key = encoding.b64decode(__ENV.JWT_SECRET);
    return `${body}.${crypto.hmac('sha256', key, body, 'base64rawurl')}`;
}

let headers;

export default function () {
    if (!headers) {
        headers = { Authorization: `Bearer ${createToken(__VU)}` };
        sleep(Math.random() * POLL_SECONDS);   // 모두 같은 순간에 요청하지 않도록 흩뿌림
    }
    const started = Date.now();
    const response = http.get(`${__ENV.BASE_URL}/api/friends`, { headers, timeout: '10s' });
    check(response, { '200': r => r.status === 200 });
    sleep(Math.max(0, POLL_SECONDS - (Date.now() - started) / 1000));
}
