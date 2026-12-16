package archexample.entity.ok;

import java.util.function.IntConsumer;

/** UsedEntity의 변경 메서드를 직접 부르거나 메서드 참조(::)로 쓰는 예시. */
public class UsedEntityCaller {

    private final UsedEntity entity;

    public UsedEntityCaller(UsedEntity entity) {
        this.entity = entity;
    }

    public void direct() {
        entity.rename("renamed");
    }

    public IntConsumer reference() {
        return entity::increase;
    }
}
