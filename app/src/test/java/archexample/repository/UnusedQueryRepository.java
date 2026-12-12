package archexample.repository;

import java.util.List;
import org.springframework.data.repository.Repository;

/** B-17을 일부러 어긴 예시: 아무도 부르지 않는 조회 메서드. com.gitjoop 밖에 두어 전체 검사에 들어가지 않는다. */
public interface UnusedQueryRepository extends Repository<Object, Long> {

    List<Object> findNobodyCalls();
}
