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
    document.getElementById('muzikEmpty').hidden = !empty;
    document.getElementById('muzikStats').hidden = empty;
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

document.addEventListener('DOMContentLoaded', async () => {
    const userId = localStorage.getItem('userId');

    if (!userId || !isLoggedIn()) {
        alert("로그인 정보가 없습니다. 다시 로그인해 주세요.");
        window.location.href = 'lobby.html';
        return;
    }

    try {
        const response = await fetch(`${SERVER_URL}/api/users/${userId}/stats`, {
            method: 'GET',
            headers: authHeaders()
        });

        if (response.ok) {
            renderMuzikStats(await response.json());
        } else {
            alert("전적 정보를 불러오지 못했습니다.");
        }
    } catch (error) {
        alert("전적 정보를 불러오지 못했습니다.");
    }
});
