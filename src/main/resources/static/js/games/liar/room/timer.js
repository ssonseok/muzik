// 라이어 방 - 단계 카운트다운. 서버가 보낸 "단계 종료 시각"과 서버 시계 차이로 남은 시간을 계산하므로
// 사람마다 시계가 달라도, 새로고침해도 남은 시간이 맞게 보인다.

function remainingMs() {
    return Math.max(0, state.endsAt - (Date.now() + state.clockOffset));
}

function updateTimer() {
    if (!state.endsAt || !playingNow()) {
        el.timerWrap.hidden = true;
        return;
    }
    el.timerWrap.hidden = false;
    const remaining = remainingMs();
    const ratio = state.phaseTotalMs > 0 ? Math.min(1, remaining / state.phaseTotalMs) : 0;
    el.timerFill.style.width = `${ratio * 100}%`;
    el.timerFill.classList.toggle('warn', remaining <= 5000 && remaining > 3000);
    el.timerFill.classList.toggle('danger', remaining <= 3000);
    el.timerText.textContent = `${Math.ceil(remaining / 1000)}초`;
}

function startTimerLoop() {
    clearInterval(state.timerHandle);
    state.timerHandle = setInterval(updateTimer, 200);
    updateTimer();
}

/** 단계 방송·상태 조회에서 받은 시각 정보 반영 */
function syncClock(endsAt, serverNow) {
    state.clockOffset = serverNow - Date.now();
    state.endsAt = endsAt;
    state.phaseTotalMs = Math.max(0, endsAt - serverNow);
}
