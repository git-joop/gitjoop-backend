package archexample.query;

import jakarta.persistence.EntityManager;

/** B-19를 일부러 어긴 예시: EntityManager로 네이티브 쿼리를 만든다. com.gitjoop 밖에 두어 전체 검사에 들어가지 않는다. */
public class NativeQueryExample {

    private final EntityManager em;

    public NativeQueryExample(EntityManager em) {
        this.em = em;
    }

    public int clear() {
        return em.createNativeQuery("delete from delivery").executeUpdate();
    }
}
