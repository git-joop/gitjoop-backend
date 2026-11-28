package com.gitjoop.core.subscription;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriberRepository extends JpaRepository<Subscriber, Long> {

    Optional<Subscriber> findByEmail(String email);

    Optional<Subscriber> findByUnsubscribeToken(String unsubscribeToken);

    Optional<Subscriber> findByVerificationTokenHash(String verificationTokenHash);
}
