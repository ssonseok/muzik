package son.suck.muzik.perf;

import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

/**
 * Hibernate 통계로 "실제로 DB에 보낸 SQL 문장 수"를 센다.
 * 측정 전 영속성 컨텍스트를 비워서(clear) 1차 캐시 덕분에 쿼리가 덜 나가는 착시를 없앤다.
 */
public class QueryCounter {

    private final EntityManager em;
    private final Statistics statistics;

    public QueryCounter(EntityManager em) {
        this.em = em;
        this.statistics = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        this.statistics.setStatisticsEnabled(true);
    }

    public long count(Runnable action) {
        em.flush();
        em.clear();
        statistics.clear();

        action.run();

        em.flush(); // 변경 감지로 나가는 UPDATE 까지 포함
        return statistics.getPrepareStatementCount();
    }
}
