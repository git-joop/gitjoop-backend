package archexample.entity.ok;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;

/** B-17(엔티티)을 통과하는 예시: 다른 클래스가 부르는 변경 메서드, 메서드 참조로 쓰는 변경 메서드, getter, public이 아닌 JPA 콜백. */
@Entity
public class UsedEntity {

    @Id
    private Long id;

    private String name = "";

    private int count;

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getCount() {
        return count;
    }

    public void rename(String name) {
        this.name = name;
    }

    public void increase(int amount) {
        this.count += amount;
    }

    @PrePersist
    void beforeInsert() {
        if (name.isEmpty()) {
            name = "new";
        }
    }
}
