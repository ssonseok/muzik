// 마피아 방 - 게임 시작·다시 시작·종료·방 나가기
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

function handleGameEnd(data) {

    gamePhase.textContent = 'END';
    timer.textContent = '-';

    hideAllGameAreas();

    // 게임 종료 메시지
    gameMessage.textContent =
        data.message || '게임이 종료되었습니다.';

    // 게임 로그
    addSystemChat(
        `🏆 ${data.message}`
    );

    // ============================
    // 최종 결과 출력
    // ============================

    if (data.results && data.results.length > 0) {

        let resultMessage = '';

        resultMessage += '━━━━━━━━━━━━━━\n';
        resultMessage += '🏆 최종 게임 결과\n';
        resultMessage += '━━━━━━━━━━━━━━\n';

        resultMessage += `승리 팀: ${
            data.winner === 'MAFIA'
                ? '마피아 팀'
                : '시민 팀'
        }\n\n`;

        data.results.forEach(player => {

            const aliveText =
                player.left
                    ? '탈주'
                    : player.alive ? '생존' : '사망';

            resultMessage +=
                `${player.nickname} → ` +
                `${player.role} / ` +
                `${aliveText}\n`;
        });

        resultMessage +=
            '━━━━━━━━━━━━━━';

        addSystemChat(resultMessage);
    }

    // ============================
    // 다시 게임 시작
    // ============================

    if (isMyHost) {

        startGameBtn.style.display = 'block';
        startGameBtn.disabled = false;
        startGameBtn.textContent = '다시 게임 시작';

    } else {

        startGameBtn.style.display = 'none';
    }
}

async function startGame() {

    try {

        const response = await fetch(
            `${ROOMS_API}/${roomId}/start`,
            {
                method: 'POST',
                headers: authHeaders()
            }
        );

        if (response.status === 401) {
            return; // 알림·이동은 config.js 에서 공통 처리
        }

        if (!response.ok) {

            const message = await readErrorMessage(response);

            alert(
                message || '게임 시작에 실패했습니다.'
            );

            return;
        }

    } catch (error) {

        console.error('게임 시작 실패:', error);

        alert('게임 시작 중 오류가 발생했습니다.');
    }
}

async function restartGame() {

    try {
        const response = await fetch(
            `${ROOMS_API}/${roomId}/restart`,
            {
                method: 'POST',
                headers: authHeaders(true)
            }
        );

        if (!response.ok) {
            const message = await readErrorMessage(response);

            throw new Error(
                message || '게임 재시작에 실패했습니다.'
            );
        }

        currentDay = 1;
        isFirstNight = true;

        startGameBtn.disabled = false;
        startGameBtn.textContent = '게임 시작';

        loadMyInfo();
        loadParticipants();

    } catch (error) {
        console.error('게임 재시작 실패:', error);

        alert(
            error.message ||
            '게임 재시작 중 오류가 발생했습니다.'
        );
    }
}

async function leaveRoom() {

    // 게임 진행 중에 나가면 서버가 탈주(사망)로 처리하므로 미리 알린다
    const inGame = !['WAITING', 'END', ''].includes(gamePhase.textContent.trim());
    const confirmLeave = confirm(inGame
        ? '게임 진행 중에 나가면 탈주(사망) 처리됩니다. 정말 나가시겠습니까?'
        : '정말 방을 나가시겠습니까?');

    if (!confirmLeave) {
        return;
    }

    try {

        const response = await fetch(
            `${ROOMS_API}/${roomId}/leave`,
            {
                method: 'DELETE',
                headers: authHeaders()
            }
        );

        if (!response.ok) {

            const message = await readErrorMessage(response);

            alert(
                message || '방 나가기에 실패했습니다.'
            );

            return;
        }

        if (stompClient) {
            stompClient.disconnect();
        }

        window.location.href =
            'mafiaGame.html';

    } catch (error) {

        console.error('방 나가기 실패:', error);

        alert('방 나가기 중 오류가 발생했습니다.');
    }
}
