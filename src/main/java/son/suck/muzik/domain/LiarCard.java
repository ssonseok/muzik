package son.suck.muzik.domain;

/**
 * 한 사람에게 보여 주는 카드. 클라이언트로 그대로 보내는 값이므로 역할(LiarRole)을 담지 않는다.
 *
 * @param category 카테고리 (모두에게 공개)
 * @param word     제시어 (라이어는 null)
 * @param notice   역할 안내 문구 (시민·바보는 null — 바보는 시민과 같은 모양의 카드를 받는다)
 */
public record LiarCard(String category, String word, String notice) {
}
