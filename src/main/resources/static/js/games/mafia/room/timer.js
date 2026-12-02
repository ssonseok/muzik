// 마피아 방 - 단계별 남은 시간 표시
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

function startTimer(seconds) {

    clearInterval(timerInterval);

    let remainingSeconds = seconds;

    function updateTimer() {

        const minutes =
            Math.floor(remainingSeconds / 60);

        const secondsValue =
            remainingSeconds % 60;

        const timeText =
            `${String(minutes).padStart(2, '0')}:` +
            `${String(secondsValue).padStart(2, '0')}`;

        // ================================
        // HEADER TIMER
        // ================================

        timer.textContent = timeText;

        // ================================
        // GAME AREA TIMER
        // 현재 Phase에 맞는 타이머만 변경
        // ================================

        switch (gamePhase.textContent) {

            case 'NIGHT':

                document.getElementById('nightTimer')
                    .textContent = timeText;

                break;

            case 'DAY':

                document.getElementById('dayTimer')
                    .textContent = timeText;

                break;

            case 'VOTE':

                document.getElementById('voteTimer')
                    .textContent = timeText;

                break;

            case 'DEFENSE':

                document.getElementById('defenseTimer')
                    .textContent = timeText;

                break;
        }
    }

    // 시작하자마자 한 번 표시
    updateTimer();

    timerInterval = setInterval(() => {

        remainingSeconds--;

        updateTimer();

        if (remainingSeconds <= 0) {

            clearInterval(timerInterval);

            timer.textContent = '00:00';

            switch (gamePhase.textContent) {

                case 'NIGHT':
                    document.getElementById('nightTimer')
                        .textContent = '00:00';
                    break;

                case 'DAY':
                    document.getElementById('dayTimer')
                        .textContent = '00:00';
                    break;

                case 'VOTE':
                    document.getElementById('voteTimer')
                        .textContent = '00:00';
                    break;

                case 'DEFENSE':
                    document.getElementById('defenseTimer')
                        .textContent = '00:00';
                    break;
            }
        }

    }, 1000);
}
