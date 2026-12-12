package archexample.repository.ok;

import java.util.List;
import java.util.Optional;
import java.util.function.LongFunction;

/** UsedRepository의 메서드를 직접 부르거나 메서드 참조(::)로 쓰는 예시. */
public class UsedRepositoryCaller {

    private final UsedRepository repository;

    public UsedRepositoryCaller(UsedRepository repository) {
        this.repository = repository;
    }

    public List<Object> direct() {
        return repository.findCalledByOtherClass();
    }

    public LongFunction<Optional<Object>> reference() {
        return repository::findReferenced;
    }

    public List<Object> throughDefault() {
        return repository.findAllThroughDefault();
    }
}
