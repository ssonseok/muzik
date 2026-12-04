// 라이어 방 - 이벤트 연결과 페이지 시작. 모든 파일 다음에 마지막으로 로드 (실행 코드는 이 파일에만)

el.startBtn.addEventListener('click', startGame);
el.leaveBtn.addEventListener('click', leaveRoom);
el.chatForm.addEventListener('submit', sendChat);
el.guessForm.addEventListener('submit', submitGuess);
el.flipCard.addEventListener('click', () => el.flipCard.classList.toggle('open'));
el.resultCloseBtn.addEventListener('click', () => el.resultModal.classList.remove('show'));

async function init() {
    if (!roomId) {
        alert('방 정보가 없습니다.');
        window.location.href = LOBBY_PAGE;
        return;
    }
    if (!requireLogin()) {
        return;
    }
    el.myInfo.textContent = localStorage.getItem('nickname') || '';
    startTimerLoop();
    if (await loadRoom()) {
        renderAll();
        connectWebSocket();
    }
}

init();
