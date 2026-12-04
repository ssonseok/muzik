// 라이어 방 - 화면 요소 모음 (선언만)

const el = {
    roomTitle: document.getElementById('roomTitle'),
    modeBadge: document.getElementById('modeBadge'),
    categoryBadge: document.getElementById('categoryBadge'),
    myInfo: document.getElementById('myInfo'),
    leaveBtn: document.getElementById('leaveRoomBtn'),

    playerList: document.getElementById('playerList'),
    playerCount: document.getElementById('playerCount'),

    phaseTitle: document.getElementById('phaseTitle'),
    roundText: document.getElementById('roundText'),
    phaseHint: document.getElementById('phaseHint'),
    timerWrap: document.getElementById('timerWrap'),
    timerFill: document.getElementById('timerFill'),
    timerText: document.getElementById('timerText'),
    orderChips: document.getElementById('orderChips'),
    startArea: document.getElementById('startArea'),
    startBtn: document.getElementById('startBtn'),
    startHint: document.getElementById('startHint'),
    turnBanner: document.getElementById('turnBanner'),

    cardPanel: document.getElementById('cardPanel'),
    flipCard: document.getElementById('flipCard'),
    cardCategory: document.getElementById('cardCategory'),
    cardWord: document.getElementById('cardWord'),
    cardNotice: document.getElementById('cardNotice'),

    guessBox: document.getElementById('guessBox'),
    guessForm: document.getElementById('guessForm'),
    guessInput: document.getElementById('guessInput'),
    guessCategory: document.getElementById('guessCategory'),

    chatLog: document.getElementById('chatLog'),
    chatForm: document.getElementById('chatForm'),
    chatInput: document.getElementById('chatInput'),
    chatSendBtn: document.getElementById('chatSendBtn'),

    resultModal: document.getElementById('resultModal'),
    resultTitle: document.getElementById('resultTitle'),
    resultReason: document.getElementById('resultReason'),
    resultReveal: document.getElementById('resultReveal'),
    resultCloseBtn: document.getElementById('resultCloseBtn'),

    toast: document.getElementById('toast')
};

let toastTimer = null;

/** 잠깐 떴다 사라지는 안내 (서버 알림, 오류 등) */
function showToast(message) {
    el.toast.textContent = message;
    el.toast.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.toast.classList.remove('show'), 2600);
}
