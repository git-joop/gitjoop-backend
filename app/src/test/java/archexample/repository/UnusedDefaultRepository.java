package archexample.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/** B-17을 일부러 어긴 예시: 아무도 부르지 않는 default 메서드. 그것이 부르는 조회 메서드는 통과한다. */
public interface UnusedDefaultRepository extends Repository<Object, Long> {

    default Optional<Object> findFirstNobodyCalls() {
        return findCalledByDefault().stream().findFirst();
    }

    List<Object> findCalledByDefault();
}
