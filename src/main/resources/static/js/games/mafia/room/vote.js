// 마피아 방 - 낮 투표(1차 지목)와 최후 변론 찬반 투표
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

async function sendNominationVote() {

    if (!selectedTargetId) {
        alert('투표할 플레이어를 선택하세요.');
        return;
    }

    try {

        const response = await fetch(
            `${MAFIA_API}/vote/nomination`,
            {
                method: 'POST',
                headers: authHeaders(true),
                body: JSON.stringify({
                    roomId: Number(roomId),
                    targetId: selectedTargetId
                })
            }
        );

        if (!response.ok) {

            const message =
                await readErrorMessage(response);

            alert(
                message ||
                '투표에 실패했습니다.'
            );

            return;
        }

        alert('투표가 접수되었습니다.');

        voteBtn.disabled = true;

    } catch (error) {

        console.error(
            '1차 지목 투표 실패:',
            error
        );

        alert('투표 중 오류가 발생했습니다.');
    }
}

async function sendDefenseVote(isAgree) {

    try {

        const response = await fetch(
            `${MAFIA_API}/vote/defense`,
            {
                method: 'POST',
                headers: authHeaders(true),
                body: JSON.stringify({
                    roomId: Number(roomId),
                    agree: isAgree
                })
            }
        );

        if (!response.ok) {

            const message =
                await readErrorMessage(response);

            alert(
                message ||
                '찬반 투표에 실패했습니다.'
            );

            return;
        }

        defenseAgreeBtn.disabled = true;
        defenseDisagreeBtn.disabled = true;

    } catch (error) {

        console.error(
            '찬반 투표 실패:',
            error
        );

        alert('찬반 투표 중 오류가 발생했습니다.');
    }
}

function renderVoteTargets(participants) {

    voteTargetArea.innerHTML = '';

    participants.forEach(participant => {

        if (!participant.alive) {
            return;
        }

        const button = document.createElement('button');

        button.classList.add('target-player');

        button.textContent =
            participant.nickname;

        button.type = 'button';

        button.addEventListener(
            'click',
            function () {

                selectedTargetId =
                    participant.participantId;

                // 선택된 버튼 표시
                const buttons =
                    voteTargetArea.querySelectorAll('.target-player');

                buttons.forEach(btn => {
                    btn.classList.remove('selected');
                });

                button.classList.add('selected');
            }
        );

        voteTargetArea.appendChild(button);
    });
}

async function loadVoteTargets() {

    try {

        const response = await fetch(
            `${ROOMS_API}/${roomId}/participants`,
            {
                method: 'GET',
                headers: authHeaders()
            }
        );

        if (!response.ok) {
            throw new Error(
                '투표 대상 조회 실패'
            );
        }

        const participants =
            await response.json();

        renderVoteTargets(participants);

    } catch (error) {

        console.error(
            '투표 대상 조회 실패:',
            error
        );
    }
}
