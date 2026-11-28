package com.gitjoop.core.delivery;

import com.gitjoop.core.run.DailyRun;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    List<Delivery> findByRun(DailyRun run);

    Optional<Delivery> findByMessageId(String messageId);
}
