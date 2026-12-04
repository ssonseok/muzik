/** 카드 상태: message 가 있으면 그 문구만(기록 없음·불러오기 실패), null 이면 통계 본문을 보여준다 */
function showSection(prefix, message) {
    const notice = document.getElementById(prefix + 'Empty');
    notice.hidden = message === null;
    if (message !== null) {
        notice.textContent = message;
    }
    document.getElementById(prefix + 'Stats').hidden = message !== null;
}

/** 정답률: 출제 곡 수를 모르면(null) "-" */
function formatAccuracy(accuracy) {
    return accuracy === null || accuracy === undefined ? '-' : accuracy + '%';
}

/** 장르 한 줄: 이름 + 정답률 (맞힌/출제) + 막대. 사용자 데이터는 textContent 로만 넣는다 */
function createGenreRow(genre) {
    const row = document.createElement('div');
    row.className = 'genre-row';

    const head = document.createElement('div');
    head.className = 'genre-row-head';
    const name = document.createElement('span');
    name.textContent = genre.genre;
    const value = document.createElement('span');
    value.textContent = genre.musicCount > 0
        ? `${formatAccuracy(genre.accuracy)} (${genre.correctCount} / ${genre.musicCount})`
        : `- (${genre.plays}판)`;
    head.append(name, value);

    const meter = document.createElement('div');
    meter.className = 'stat-meter';
    const fill = document.createElement('div');
    fill.className = 'stat-meter-fill';
    fill.style.width = (genre.accuracy ?? 0) + '%';
    meter.appendChild(fill);

    row.append(head, meter);
    return row;
}

function renderMuzikStats(data) {
    const empty = !data.totalGames;
    showSection('muzik', empty ? '아직 플레이한 기록이 없어요' : null);
    if (empty) {
        return;
    }

    document.getElementById('totalGames').textContent = data.totalGames;
    document.getElementById('winCount').textContent = data.winCount;
    document.getElementById('winRate').textContent = data.winRate;
    document.getElementById('maxScore').textContent = data.maxScore;

    document.getElementById('accuracy').textContent = formatAccuracy(data.accuracy);
    document.getElementById('accuracyBar').style.width = (data.accuracy ?? 0) + '%';
    document.getElementById('accuracyDetail').textContent = data.musicCount > 0
        ? `맞힌 곡 ${data.correctCount} / 출제 ${data.musicCount}`
        : '정답률은 새 기록부터 집계돼요';

    const genreList = document.getElementById('genreList');
    genreList.replaceChildren(...data.genres.map(createGenreRow));
}

const ROLE_NAMES = { MAFIA: '마피아', POLICE: '경찰', DOCTOR: '의사', SOLDIER: '군인', CITIZEN: '시민' };

/** 직업 한 줄: 이름 + 승률 (이긴 판/한 판), 해본 적 없으면 "-" */
function createRoleRow(role, label) {
    const row = document.createElement('div');
    row.className = 'genre-row';

    const head = document.createElement('div');
    head.className = 'genre-row-head';
    const name = document.createElement('span');
    name.textContent = label || ROLE_NAMES[role.role] || role.role;
    const value = document.createElement('span');
    value.textContent = role.plays > 0
        ? `${formatAccuracy(role.winRate)} (${role.wins} / ${role.plays})`
        : '-';
    head.append(name, value);

    const meter = document.createElement('div');
    meter.className = 'stat-meter';
    const fill = document.createElement('div');
    fill.className = 'stat-meter-fill';
    fill.style.width = (role.winRate ?? 0) + '%';
    meter.appendChild(fill);

    row.append(head, meter);
    return row;
}

function renderMafiaStats(data) {
    const empty = !data.totalGames;
    showSection('mafia', empty ? '아직 플레이한 기록이 없어요' : null);
    if (empty) {
        return;
    }

    document.getElementById('mafiaTotalGames').textContent = data.totalGames;
    document.getElementById('mafiaWinCount').textContent = data.winCount;
    document.getElementById('mafiaWinRate').textContent = data.winRate;
    document.getElementById('mafiaLeaves').textContent = data.leaves;
    document.getElementById('roleList').replaceChildren(...data.roles.map(role => createRoleRow(role)));
}

/** 통계 API 하나를 불러와 그리기. 실패해도 다른 게임 카드는 영향받지 않게 true/false 로 알린다 */
async function loadStats(userId, path, prefix, render) {
    try {
        const response = await fetch(`${SERVER_URL}/api/users/${userId}/${path}`, {
            method: 'GET',
            headers: authHeaders()
        });
        if (!response.ok) {
            showSection(prefix, '불러오지 못했어요');
            return false;
        }
        render(await response.json());
        return true;
    } catch (error) {
        showSection(prefix, '불러오지 못했어요');
        return false;
    }
}

/** 라이어: 모드별로 묶어서 역할별 승률 (바보 모드의 라이어는 "바보") */
function createLiarModeBlock(modeStat) {
    const block = document.createElement('div');
    block.className = 'mode-block';

    const title = document.createElement('div');
    title.className = 'stat-section-title';
    title.textContent = `${modeStat.modeName} 모드`;
    block.appendChild(title);

    modeStat.roles.forEach(role => {
        // 마피아와 같은 한 줄 모양 (이름 + 승률 (이긴 판/한 판) + 막대)
        block.appendChild(createRoleRow({role: role.role, plays: role.plays, wins: role.wins, winRate: role.winRate}, role.roleName));
    });
    return block;
}

function renderLiarStats(data) {
    const empty = !data.totalGames;
    showSection('liar', empty ? '아직 플레이한 기록이 없어요' : null);
    if (empty) {
        return;
    }

    document.getElementById('liarTotalGames').textContent = data.totalGames;
    document.getElementById('liarWinCount').textContent = data.winCount;
    document.getElementById('liarWinRate').textContent = data.winRate;
    document.getElementById('liarLeaves').textContent = data.leaves;
    document.getElementById('liarModeList').replaceChildren(...data.modes.map(createLiarModeBlock));
}

// ---------------- 탭 ----------------

const STAT_TABS = ['muzik', 'mafia', 'liar'];

function selectTab(name) {
    STAT_TABS.forEach(tab => {
        const active = tab === name;
        document.getElementById(`panel-${tab}`).hidden = !active;
        const button = document.querySelector(`.tp-tab[data-tab="${tab}"]`);
        button.classList.toggle('active', active);
        button.setAttribute('aria-selected', String(active));
    });
}

// ---------------- 시작 ----------------

document.addEventListener('DOMContentLoaded', async () => {
    // 들어온 로비의 게임 탭을 먼저 보여 주고, 테마(색·글꼴)도 같은 게임 것 (pageTheme.js)
    document.getElementById('logoTitle').textContent = PAGE_THEME.title;
    document.title = `내 정보 - ${PAGE_THEME.title}`;
    document.getElementById('backBtn').addEventListener('click', () => {
        location.href = PAGE_THEME.lobby;
    });
    document.querySelectorAll('.tp-tab').forEach(button =>
        button.addEventListener('click', () => selectTab(button.dataset.tab)));
    selectTab(PAGE_THEME_KEY);

    const userId = localStorage.getItem('userId');
    if (!userId || !isLoggedIn()) {
        alert("로그인 정보가 없습니다. 다시 로그인해 주세요.");
        window.location.href = PAGE_THEME.lobby;
        return;
    }
    document.getElementById('myInfo').textContent = localStorage.getItem('nickname') || '';

    // 세 게임을 동시에 불러온다. 하나가 실패해도 그 탭에만 안내가 뜬다 (loadStats)
    await Promise.all([
        loadStats(userId, 'stats', 'muzik', renderMuzikStats),
        loadStats(userId, 'mafia-stats', 'mafia', renderMafiaStats),
        loadStats(userId, 'liar-stats', 'liar', renderLiarStats)
    ]);
});
