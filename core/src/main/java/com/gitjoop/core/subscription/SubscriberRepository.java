package com.gitjoop.core.subscription;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubscriberRepository extends JpaRepository<Subscriber, Long> {

    Optional<Subscriber> findByEmail(String email);

    Optional<Subscriber> findByUnsubscribeToken(String unsubscribeToken);

    Optional<Subscriber> findByVerificationTokenHash(String verificationTokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Subscriber s where s.email = :email")
    Optional<Subscriber> findForUpdateByEmail(@Param("email") String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Subscriber s where s.verificationTokenHash = :hash")
    Optional<Subscriber> findForUpdateByVerificationTokenHash(@Param("hash") String verificationTokenHash);

    boolean existsByUnsubscribeToken(String unsubscribeToken);

    @Modifying
    @Query("delete from Subscriber s where s.unsubscribeToken = :token")
    int deleteByUnsubscribeToken(@Param("token") String unsubscribeToken);

    @Modifying
    @Query("delete from Subscriber s where s.status = :status and s.verificationExpiresAt < :now")
    int deleteExpired(@Param("status") SubscriberStatus status, @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Subscriber s where s.status = :status"
            + " and (s.welcomeRunId is null or s.welcomeRunId <> :runId) order by s.id")
    List<Subscriber> findRecipientsOfRun(@Param("status") SubscriberStatus status, @Param("runId") long runId);
}
