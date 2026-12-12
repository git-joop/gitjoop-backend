package archexample.repository.ok;

import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** B-17을 통과하는 예시: 다른 클래스가 부르는 메서드, 메서드 참조로 쓰는 메서드, default 메서드가 부르는 메서드. */
public interface UsedRepository extends Repository<Object, Long> {

    List<Object> findCalledByOtherClass();

    Optional<Object> findReferenced(long id);

    default List<Object> findAllThroughDefault() {
        return findCalledByDefault();
    }

    List<Object> findCalledByDefault();
}
