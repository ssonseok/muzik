// 라이어 방 - 공통 상수·상태. 가장 먼저 로드한다 (선언만, 실행은 main.js)

// 이 페이지는 자체 웹소켓이 있어 config.js 의 접속 연결을 생략
window.HAS_OWN_SOCKET = true;

const LIAR_API = `${API_BASE}/liar/rooms`;
const LOBBY_PAGE = 'liarGame.html';

const roomId = new URLSearchParams(window.location.search).get('roomId');
const myUserId = Number(localStorage.getItem('userId'));

const MODE_NAMES = {NORMAL: '일반', FOOL: '바보', SPY: '스파이'};
const MODE_MIN_PLAYERS = {NORMAL: 3, FOOL: 3, SPY: 5};

/** 단계 표시 (서버 LiarPhase) */
const PHASE_TITLES = {
    WAITING: '⏳ 대기 중',
    CARD: '🃏 카드 확인',
    EXPLAIN: '🎤 설명 시간',
    DISCUSS: '🗣 토론 시간',
    VOTE: '🗳 투표 시간',
    GUESS: '🎯 마지막 기회!',
    END: '🏁 끝'
};

const PHASE_HINTS = {
    WAITING: '방장이 시작을 누르면 게임이 시작돼요.',
    CARD: '카드를 눌러 뒤집어 내 역할과 제시어를 확인하세요!',
    EXPLAIN: '차례인 사람만 말할 수 있어요. 10초 안에 제시어를 설명해 보세요. (여러 번 보내도 돼요)',
    DISCUSS: '누가 라이어일까요? 자유롭게 토론하세요.',
    VOTE: '라이어라고 생각하는 사람을 지목하세요. 마감 전에는 바꿀 수 있어요.',
    GUESS: '지목된 라이어가 제시어를 맞히는 중이에요...'
};

const state = {
    stompClient: null,
    room: null,              // {roomName, mode, modeName, minPlayers}
    participants: [],        // [{participantId, userId, nickname, host, left}]
    myParticipantId: null,
    phase: 'WAITING',
    round: 1,
    endsAt: 0,               // 단계 종료 시각 (서버 시계 기준 epoch ms)
    clockOffset: 0,          // 서버 시계 - 내 시계 (ms)
    phaseTotalMs: 0,
    speakerId: null,
    order: [],               // [{participantId, nickname}]
    removedIds: new Set(),   // 나갔거나 제거된 참가자
    myCard: null,            // {category, word, notice}
    canGuess: false,
    myVote: null,
    voteStatus: null,        // {voted, total}
    timerHandle: null,
    cardAutoFlipped: false
};
