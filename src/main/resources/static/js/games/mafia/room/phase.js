// 마피아 방 - 단계(밤·낮·투표·변론) 전환 화면과 게임 진행 메시지
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

function handlePhase(data) {

    const phase = data.phase;
    if (!phase) return;

    gamePhase.textContent = phase;
    document.body.dataset.phase = phase;   // CSS 가 단계별로 보이는 요소를 정한다 (예: 게임 중에는 시작 버튼 숨김)

    hideAllGameAreas();
    gameAreaPanel.classList.remove(
        'phase-night',
        'phase-day',
        'phase-vote',
        'phase-defense'
    );

    switch (phase) {

        case 'WAITING':

            setGeneralChatState(true);

            gameMessage.textContent =
                '게임이 곧 시작됩니다.';

            startTimer(10);
            break;

        case 'NIGHT':
            gameAreaPanel.classList.add('phase-night');
            // 밤이 새로 시작될 때 능력 버튼 초기화
            nightActionBtn.disabled = false;

            // 밤에는 공용 채팅 금지
            setGeneralChatState(false);

            if (!isFirstNight) {
                currentDay++;
            }

            isFirstNight = false;

            nightArea.style.display = 'block';

            gameMessage.textContent =
                '밤이 되었습니다.';

            addSystemChat(
                `🌙 ${currentDay}일차 밤이 시작되었습니다.`
            );

            loadMyInfo();

            startTimer(30);

            break;

        case 'DAY': {
            gameAreaPanel.classList.add('phase-day');
            // 낮에는 공용 채팅 가능
            setGeneralChatState(true);

            dayArea.style.display = 'block';

            gameMessage.textContent =
                '낮이 되었습니다. 토론을 시작하세요.';

            addSystemChat(
                `☀️ ${currentDay}일차 낮이 시작되었습니다.`
            );

            const count =
                parseInt(playerCount.textContent);

            startTimer(
                30 + (count * 5)
            );

            break;
        }

        case 'VOTE': {
            gameAreaPanel.classList.add('phase-vote');
            // 투표 중에도 공용 채팅 가능
            setGeneralChatState(true);

            // 새로운 투표 시작
            voteBtn.disabled = false;

            voteArea.style.display = 'block';

            gameMessage.textContent =
                '투표할 플레이어를 선택하세요.';

            loadVoteTargets();

            addSystemChat(
                `🗳️ ${currentDay}일차 투표가 시작되었습니다.`
            );

            const count =
                parseInt(playerCount.textContent);

            startTimer(
                15 + (count * 2)
            );

            break;
        }

        case 'DEFENSE':
            gameAreaPanel.classList.add('phase-defense');
            setGeneralChatState(
                    defenseTargetParticipantId === myParticipantId
                );

            // 새로운 반론 시작
            defenseAgreeBtn.disabled = false;
            defenseDisagreeBtn.disabled = false;

            defenseArea.style.display = 'block';

            gameMessage.textContent =
                '찬반 투표를 진행합니다.';

            addSystemChat(
                `⚖️ ${currentDay}일차 반론이 시작되었습니다.`
            );

            startTimer(15);

            break;

        default:

            setGeneralChatState(false);

            timer.textContent = '-';

            break;
    }
}

function showTransitionMessage(title, message, nextPhaseMessage) {

    gameMessage.innerHTML = `
        <div class="transition-title">${escapeHtml(title)}</div>
        <div class="transition-message">${escapeHtml(message)}</div>
        <div class="transition-next">${escapeHtml(nextPhaseMessage)}</div>
        <div class="transition-count">3</div>
    `;

    let count = 3;

    const countdown = setInterval(() => {
        count--;

        const countElement =
            gameMessage.querySelector('.transition-count');

        if (countElement) {
            countElement.textContent = count;
        }

        if (count <= 0) {
            clearInterval(countdown);
        }

    }, 1000);
}

function handleGameMessage(data) {

    // 게임 도중 누가 나감(탈주) -> 진행 안내 영역은 그대로 두고 채팅창에만 표시
    if (data.type === 'PLAYER_LEFT') {
        addSystemChat(data.message);
        return;
    }

    if (data.message) {
        gameMessage.textContent = data.message;
    }

    switch (data.type) {

        case 'GAME_STARTED':

            // 게임 시작 후 내 역할 다시 조회
            loadMyInfo();

            break;

        case 'NIGHT_RESULT':

            showTransitionMessage(
                    '☠ 밤의 결과',
                    data.message || '밤 결과가 발표되었습니다.',
                    '3초 후 낮이 시작됩니다.'
                );

            addSystemChat(
                data.message || '밤 결과가 발표되었습니다.'
            );

            loadParticipants();
            loadMyInfo();

            break;

        case 'VOTE_TIE':
            showTransitionMessage(
                    '⚖️ 투표 결과',
                    data.message || '투표 결과 동률입니다.',
                    '3초 후 밤이 시작됩니다.'
                );

                addSystemChat(
                    data.message || '투표 결과 동률입니다.'
                );

            break;

        case 'DEFENSE_START':

            defenseTargetParticipantId =
                data.targetParticipantId;

            defenseTargetNickname =
                data.message.replace(
                    '님의 최후 반론 시간입니다.',
                    ''
                );

            defenseQuestion.textContent =
                `${defenseTargetNickname}님을 처형하시겠습니까?`;

            gameMessage.textContent =
                data.message;

            addSystemChat(
                `⚖️ ${data.message}`
            );

            setGeneralChatState(
                defenseTargetParticipantId === myParticipantId
            );

            break;

        case 'EXECUTION_RESULT':
            showTransitionMessage(
                    '☠️ 처형 결과',
                    data.message,
                    '3초 후 밤이 시작됩니다.'
                );

            addSystemChat(
                data.message
            );

            loadParticipants();
            loadMyInfo();

            break;

        default:
            break;
    }
}

function hideAllGameAreas() {

    nightArea.style.display = 'none';
    dayArea.style.display = 'none';
    voteArea.style.display = 'none';
    defenseArea.style.display = 'none';
}
