package archexample.repository;

import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.repository.Repository;

/** B-17을 일부러 어긴 예시: 같은 이름의 오버로드 둘 가운데 (long)만 다른 클래스가 부르고 (long, Limit)는 아무도 부르지 않는다. */
public interface UnusedOverloadRepository extends Repository<Object, Long> {

    List<Object> findByOwnerId(long ownerId);

    List<Object> findByOwnerId(long ownerId, Limit limit);
}
