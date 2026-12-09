// 마피아 방 - 내 정보·참가자 목록 조회와 표시
// (원래 mafiaRoom.js 한 파일 -> 기능별 분리, 로드 순서는 mafiaRoom.html 참고)

async function loadMyInfo() {

    try {

        const response = await fetch(
            `${ROOMS_API}/${roomId}/my-info`,
            {
                method: 'GET',
                headers: authHeaders()
            }
        );

        if (response.status === 401) {
            return; // 알림·이동은 config.js 에서 공통 처리
        }

        if (!response.ok) {
            throw new Error('내 정보 조회 실패');
        }

        const data = await response.json();

        renderMyInfo(data);

    } catch (error) {

        console.error('내 정보 조회 실패:', error);

        gameMessage.textContent =
            '내 정보를 불러오지 못했습니다.';
    }
}

async function loadParticipants() {

    try {

        const response = await fetch(
            `${ROOMS_API}/${roomId}/participants`,
            {
                method: 'GET',
                headers: authHeaders()
            }
        );

        if (response.status === 401) {
            return; // 알림·이동은 config.js 에서 공통 처리
        }

        if (!response.ok) {
            throw new Error('참가자 목록 조회 실패');
        }

        const participants = await response.json();

        renderParticipants(participants);

    } catch (error) {

        console.error('참가자 목록 조회 실패:', error);

        gameMessage.textContent =
            '참가자 목록을 불러오지 못했습니다.';
    }
}

// 입장·퇴장 시 바뀔 수 있는 내 정보는 방장 여부뿐(방장 퇴장 시 위임) -> 목록에서 반영
function applyMyHostFromParticipants(participants) {
    const me = participants.find(p => p.participantId === myParticipantId);
    if (!me) {
        return;
    }
    isMyHost = me.host;
    hostArea.style.display = me.host ? 'block' : 'none';
}

function renderParticipants(participants) {
    playerCount.textContent = `${participants.length}명`;

    playerList.replaceChildren(...participants.map(participant => {

        const row = document.createElement('div');
        row.className = 'suspect';
        row.dataset.initial = participant.nickname.charAt(0);
        row.dataset.participantId = participant.participantId;

        if (participant.participantId === myParticipantId) {
            row.classList.add('me');
        }
        if (participant.left) {
            row.classList.add('left');
        } else if (!participant.alive) {
            row.classList.add('dead');
        }

        const info = document.createElement('div');
        const name = document.createElement('span');
        name.className = 'name';
        name.textContent = participant.nickname;
        info.appendChild(name);

        const tags = [];
        if (participant.host) {
            tags.push('👑 방장');
        }
        if (participant.participantId === myParticipantId) {
            tags.push('나');
        }
        if (participant.left) {
            tags.push('탈주');
        } else if (!participant.alive) {
            tags.push('사망');
        }
        if (tags.length > 0) {
            const tagLine = document.createElement('span');
            tagLine.className = 'tags';
            tagLine.textContent = tags.join(' · ');
            info.appendChild(tagLine);
        }

        row.appendChild(info);
        return row;
    }));
}

/** 서버 직업 코드 -> 화면 표시 이름 */
const ROLE_LABELS = {MAFIA: '마피아', POLICE: '경찰', DOCTOR: '의사', SOLDIER: '군인', CITIZEN: '시민'};

function renderMyInfo(data) {
    myParticipantId = data.participantId;

    // 내 정보가 목록보다 늦게 도착해도 "나" 표시가 맞도록
    document.querySelectorAll('.suspect').forEach(row =>
        row.classList.toggle('me', Number(row.dataset.participantId) === myParticipantId));

    myNickname.textContent = data.nickname;
    myInfoNickname.textContent = data.nickname;
    myAliveStatus.textContent = data.alive ? '생존' : '사망';
    myRoleValue = data.mafiaRole;

    // ================================
    // 마피아 채팅
    // ================================

    if (data.mafiaRole === 'MAFIA') {

        // 마피아 화면
        gameMain.classList.remove('citizen-mode');

        mafiaChatArea.style.display = 'flex';

        // 마피아 채팅 수신은 subscribeRoom()의 /user/queue/mafia-chat 에서 처리
        // (서버가 현재 마피아인 사람에게만 보내므로 역할별 구독이 필요 없음)

        mafiaChatInput.disabled = !data.alive;
        mafiaChatSendBtn.disabled = !data.alive;

    } else {

        // 시민 화면
        gameMain.classList.add('citizen-mode');

        mafiaChatArea.style.display = 'none';

        mafiaChatInput.disabled = true;
        mafiaChatSendBtn.disabled = true;
    }

    // 경찰 조사 결과 / 군인 방패 알림도 subscribeRoom()의 /user/queue/** 에서 수신

    // ================================
    // 역할 표시
    // ================================

    if (data.mafiaRole) {
        myRole.textContent = ROLE_LABELS[data.mafiaRole] || data.mafiaRole;
    } else {
        myRole.textContent = '게임 시작 후 공개';
    }

    // ================================
    // 방장
    // ================================

    if (data.host) {
        isMyHost = true;
        hostArea.style.display = 'block';
    } else {
        isMyHost = false;
        hostArea.style.display = 'none';
    }

    // ================================
    // 게임 단계
    // ================================

    if (data.gamePhase) {
        gamePhase.textContent = data.gamePhase;
        document.body.dataset.phase = data.gamePhase;
    }

    renderNightAction();
}
