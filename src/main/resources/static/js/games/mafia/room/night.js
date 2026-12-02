// 마피아 방 - 밤 행동(마피아·경찰·의사·군인)과 개인 결과(경찰 조사, 군인 방어)
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

function handlePoliceInvestigationResult(data) {

    if (!data) {
        return;
    }

    // 경찰 본인만 처리
    if (myRoleValue !== 'POLICE') {
        return;
    }

    const resultMessage =
        data.isMafia
            ? `${data.targetNickname}님은 마피아입니다.`
            : `${data.targetNickname}님은 마피아가 아닙니다.`;

    const messageElement =
        document.createElement('div');

    messageElement.textContent =
        `🔎 [경찰 조사] ${resultMessage}`;

    // 경찰 조사 결과 전용 스타일
    messageElement.style.fontWeight = 'bold';
    messageElement.style.color = '#d4a017';
    messageElement.style.margin = '5px 0';

    chatMessages.appendChild(messageElement);

    chatMessages.scrollTop =
        chatMessages.scrollHeight;

}

function handleSoldierShieldMessage(data) {

    if (!data) {
        return;
    }

    const messageElement =
        document.createElement('div');

    messageElement.textContent =
        `${data.message}`;

    messageElement.style.fontWeight = 'bold';
    messageElement.style.margin = '5px 0';

    chatMessages.appendChild(messageElement);

    chatMessages.scrollTop =
        chatMessages.scrollHeight;
}

function renderNightAction() {

    nightTargetArea.innerHTML = '';
    selectedTargetId = null;

    if (!myRoleValue) {
        nightActionBtn.style.display = 'none';
        return;
    }

    switch (myRoleValue) {

        case 'MAFIA':
            nightRoleMessage.textContent =
                '죽일 플레이어를 선택하세요.';

            nightActionBtn.textContent = '살해하기';
            nightActionBtn.style.display = 'block';

            createNightTargetButtons();
            break;

        case 'POLICE':
            nightRoleMessage.textContent =
                '조사할 플레이어를 선택하세요.';

            nightActionBtn.textContent = '조사하기';
            nightActionBtn.style.display = 'block';

            createNightTargetButtons();
            break;

        case 'DOCTOR':
            nightRoleMessage.textContent =
                '살릴 플레이어를 선택하세요.';

            nightActionBtn.textContent = '치료하기';
            nightActionBtn.style.display = 'block';

            createNightTargetButtons();
            break;

        case 'CITIZEN':
            nightRoleMessage.textContent =
                '이번 판은 시민입니다. 밤에는 행동할 수 없습니다.';

            nightActionBtn.style.display = 'none';
            break;

        case 'SOLDIER':
            nightRoleMessage.textContent =
                '이번 판은 군인입니다. 밤에는 행동할 수 없습니다.';

            nightActionBtn.style.display = 'none';
            break;

        default:
            nightActionBtn.style.display = 'none';
            break;
    }
}

function createNightTargetButtons() {

    loadParticipantsForNight();
}

async function loadParticipantsForNight() {

    try {

        const response = await fetch(
            `${ROOMS_API}/${roomId}/participants`,
            {
                method: 'GET',
                headers: authHeaders()
            }
        );

        if (!response.ok) {
            throw new Error('참가자 목록 조회 실패');
        }

        const participants = await response.json();

        nightTargetArea.innerHTML = '';

        participants
            .filter(participant => participant.alive)
            .forEach(participant => {

                const button =
                    document.createElement('button');

                button.type = 'button';
                button.classList.add('target-player');

                button.textContent =
                    participant.nickname;

                button.addEventListener('click', () => {

                    selectedTargetId =
                        participant.participantId;

                    document
                        .querySelectorAll('#nightTargetArea button')
                        .forEach(btn => {
                            btn.classList.remove('selected');
                        });

                    button.classList.add('selected');

                });

                nightTargetArea.appendChild(button);
            });

    } catch (error) {

        console.error(
            '밤 대상 목록 조회 실패:',
            error
        );

        gameMessage.textContent =
            '대상 목록을 불러오지 못했습니다.';
    }
}

async function sendNightAction() {

    if (!selectedTargetId) {
        alert('행동할 대상을 선택하세요.');
        return;
    }

    let actionType;

    switch (myRoleValue) {

        case 'MAFIA':
            actionType = 'MAFIA_KILL';
            break;

        case 'DOCTOR':
            actionType = 'DOCTOR_HEAL';
            break;

        case 'POLICE':
            actionType = 'POLICE_INVESTIGATE';
            break;

        default:
            return;
    }

    try {

        const response = await fetch(
            `${MAFIA_API}/night/action`,
            {
                method: 'POST',
                headers: authHeaders(true),
                body: JSON.stringify({
                    roomId: Number(roomId),
                    targetId: selectedTargetId,
                    actionType: actionType
                })
            }
        );

        if (!response.ok) {

            const message =
                await readErrorMessage(response);

            alert(
                message || '밤 행동에 실패했습니다.'
            );

            return;
        }

        alert('밤 행동이 접수되었습니다.');

        nightActionBtn.disabled = true;

    } catch (error) {

        console.error(
            '밤 행동 실패:',
            error
        );

        alert('밤 행동 중 오류가 발생했습니다.');
    }
}
