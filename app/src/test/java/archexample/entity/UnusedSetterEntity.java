package archexample.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** B-17(엔티티)을 일부러 어긴 예시: 아무도 부르지 않는 public void 메서드. com.gitjoop 밖에 두어 전체 검사에 들어가지 않는다. */
@Entity
public class UnusedSetterEntity {

    @Id
    private Long id;

    private String name = "";

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
