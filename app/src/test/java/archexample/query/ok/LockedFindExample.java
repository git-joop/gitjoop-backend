package archexample.query.ok;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

/** B-19를 지키는 예시: em.find(잠금 포함)·persist·flush는 쿼리를 만들지 않는다. */
public class LockedFindExample {

    private final EntityManager em;

    public LockedFindExample(EntityManager em) {
        this.em = em;
    }

    public Object lock(long id) {
        Object row = em.find(Object.class, id, LockModeType.PESSIMISTIC_WRITE);
        em.persist(row);
        em.flush();
        return row;
    }
}
