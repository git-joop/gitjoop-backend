package archexample.query;

import jakarta.persistence.EntityManager;
import java.util.List;

/** B-19를 일부러 어긴 예시: EntityManager로 JPQL을 만든다. com.gitjoop 밖에 두어 전체 검사에 들어가지 않는다. */
public class EntityManagerQueryExample {

    private final EntityManager em;

    public EntityManagerQueryExample(EntityManager em) {
        this.em = em;
    }

    public List<Long> pendingIds() {
        return em.createQuery("select d.id from Delivery d", Long.class).getResultList();
    }
}
