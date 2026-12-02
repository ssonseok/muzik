// 마피아 방 - 버튼 이벤트 연결과 페이지 시작. 모든 파일 다음에 마지막으로 로드
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

startGameBtn.addEventListener(
    'click',
    function () {

        if (gamePhase.textContent === 'END') {
            restartGame();
        } else {
            startGame();
        }

    }
);

leaveRoomBtn.addEventListener(
    'click',
    leaveRoom
);

mafiaChatSendBtn.addEventListener(
    'click',
    sendMafiaChat
);
mafiaChatInput.addEventListener('keydown', function (event) {

    if (event.key === 'Enter') {
        sendMafiaChat();
    }

});

document.getElementById('chatSendBtn')
    .addEventListener(
        'click',
        sendChat
    );

chatInput.addEventListener(
    'keydown',
    function (event) {

        if (event.key === 'Enter') {
            sendChat();
        }
    }
);

nightActionBtn.addEventListener(
    'click',
    sendNightAction
);
voteBtn.addEventListener(
    'click',
    sendNominationVote
);
defenseAgreeBtn.addEventListener(
    'click',
    function () {
        sendDefenseVote(true);
    }
);

defenseDisagreeBtn.addEventListener(
    'click',
    function () {
        sendDefenseVote(false);
    }
);


loadMyInfo();
loadParticipants();
connectWebSocket();
