// 마피아 방 - 화면 요소 참조
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

const myNickname = document.getElementById('myNickname');

const playerCount = document.getElementById('playerCount');
const gamePhase = document.getElementById('gamePhase');
const timer = document.getElementById('timer');

const playerList = document.getElementById('playerList');

const myInfoNickname = document.getElementById('myInfoNickname');
const myAliveStatus = document.getElementById('myAliveStatus');
const myRole = document.getElementById('myRole');

const gameMessage = document.getElementById('gameMessage');

const nightArea = document.getElementById('nightArea');
const dayArea = document.getElementById('dayArea');
const voteArea = document.getElementById('voteArea');
const defenseArea = document.getElementById('defenseArea');

const nightTargetArea = document.getElementById('nightTargetArea');
const nightActionBtn = document.getElementById('nightActionBtn');
const voteTargetArea = document.getElementById('voteTargetArea');
const voteBtn = document.getElementById('voteBtn');

const chatMessages = document.getElementById('chatMessages');
const chatInput = document.getElementById('chatInput');

const hostArea = document.getElementById('hostArea');
const startGameBtn = document.getElementById('startGameBtn');

const leaveRoomBtn = document.getElementById('leaveRoomBtn');
const nightRoleMessage =
    document.getElementById('nightRoleMessage');
const mafiaChatArea =
    document.getElementById('mafiaChatArea');

const mafiaChatMessages =
    document.getElementById('mafiaChatMessages');

const mafiaChatInput =
    document.getElementById('mafiaChatInput');
const mafiaChatSendBtn =
    document.getElementById('mafiaChatSendBtn');
const gameMain = document.querySelector('.game-main');
const gameAreaPanel = document.getElementById('gameAreaPanel');
const defenseAgreeBtn =
    document.getElementById('defenseAgreeBtn');
const defenseDisagreeBtn =
    document.getElementById('defenseDisagreeBtn');
const defenseQuestion =
    document.getElementById('defenseQuestion');
