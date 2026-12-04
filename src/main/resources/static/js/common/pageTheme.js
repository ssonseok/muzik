// =====================================================
// 내 정보·친구 관리 화면의 테마 선택 (게임마다 모양이 다르다)
// 로비에서 넘어올 때 붙는 ?from=mafia|liar 로 정하고, 없으면 노래 퀴즈(muzik) 테마.
// 테마 CSS 는 색·글꼴·그림자 같은 "변수"만 정하고, 배치는 pageBase.css 가 공통으로 처리한다.
// 새 게임 = 아래 PAGE_THEMES 에 한 줄 + theme-<게임>.css 하나.
//
// <head> 안에서 pageBase.css 다음에 동기 로드한다 (깜빡임 최소화).
// =====================================================

const PAGE_THEMES = {
    muzik: {css: 'theme-muzik.css', lobby: 'lobby.html', title: 'AZIT MUZIK'},
    mafia: {css: 'theme-mafia.css', lobby: 'mafiaGame.html', title: 'MAFIA GAME'},
    liar: {css: 'theme-liar.css', lobby: 'liarGame.html', title: 'LIAR GAME'}
};

/** 현재 화면의 테마 키 (허용된 값만) */
const PAGE_THEME_KEY = (() => {
    const from = new URLSearchParams(window.location.search).get('from');
    return Object.prototype.hasOwnProperty.call(PAGE_THEMES, from) ? from : 'muzik';
})();

const PAGE_THEME = PAGE_THEMES[PAGE_THEME_KEY];

(function applyPageTheme() {
    document.documentElement.dataset.theme = PAGE_THEME_KEY;
    const link = document.createElement('link');
    link.rel = 'stylesheet';
    link.href = PAGE_THEME.css;
    document.head.appendChild(link);
})();
