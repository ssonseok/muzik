// 마피아 방 - 방 화면 공통 상수·상태 (API 주소, 방 번호, 내 직업·방장 여부 등). 가장 먼저 로드
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

// 이 페이지는 자체 웹소켓이 있어 config.js 의 접속 연결을 생략
window.HAS_OWN_SOCKET = true;

const ROOMS_API = `${API_BASE}/mafia/rooms`;
const MAFIA_API = `${API_BASE}/mafia`;


const params = new URLSearchParams(window.location.search);
const roomId = params.get('roomId');

if (!roomId) {
    alert('방 정보가 없습니다.');
    window.location.href = 'mafiaGame.html';
} else {
    requireLogin();
}



let defenseTargetNickname = null;
let currentDay = 1;
let isFirstNight = true;
let defenseTargetParticipantId = null;


let stompClient = null;
let timerInterval = null;
let myRoleValue = null;
let selectedTargetId = null;
let isMyHost = false;
let myParticipantId = null;
