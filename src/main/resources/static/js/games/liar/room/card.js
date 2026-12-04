// 라이어 방 - 내 카드 (개인 큐로만 받는다). 바보 모드의 바보는 시민과 똑같은 모양의 카드를 받는다.

function renderCard() {
    const card = state.myCard;
    el.cardPanel.hidden = !card || state.phase === 'WAITING' || state.phase === 'END';
    if (!card) {
        return;
    }
    el.cardCategory.textContent = `카테고리: ${card.category}`;
    el.cardWord.textContent = card.word || '???';
    el.cardWord.classList.toggle('unknown', !card.word);
    el.cardNotice.textContent = card.notice || '';
}

function setCardOpen(open) {
    el.flipCard.classList.toggle('open', open);
}

function receiveCard(card) {
    state.myCard = card;
    state.cardAutoFlipped = false;
    renderCard();
}
