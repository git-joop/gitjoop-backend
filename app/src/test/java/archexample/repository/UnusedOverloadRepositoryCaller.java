package archexample.repository;

import java.util.List;

/** UnusedOverloadRepository의 (long) 판만 부르는 예시. */
public class UnusedOverloadRepositoryCaller {

    private final UnusedOverloadRepository repository;

    public UnusedOverloadRepositoryCaller(UnusedOverloadRepository repository) {
        this.repository = repository;
    }

    public List<Object> byOwner(long ownerId) {
        return repository.findByOwnerId(ownerId);
    }
}
