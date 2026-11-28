package com.gitjoop.core.subscription;

import jakarta.persistence.LockModeType;
import java.time.Instant;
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

    /** 같은 주소로 동시에 신청해도 하루 인증 메일 수를 넘지 않도록 행을 잠그고 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Subscriber s where s.email = :email")
    Optional<Subscriber> findForUpdateByEmail(@Param("email") String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Subscriber s where s.verificationTokenHash = :hash")
    Optional<Subscriber> findForUpdateByVerificationTokenHash(@Param("hash") String verificationTokenHash);

    boolean existsByUnsubscribeToken(String unsubscribeToken);

    /** 수신 거부 (DEC-15). 발송 행은 DB의 {@code on delete cascade}로 함께 지워진다. */
    @Modifying
    @Query("delete from Subscriber s where s.unsubscribeToken = :token")
    int deleteByUnsubscribeToken(@Param("token") String unsubscribeToken);

    /** 마지막 인증 토큰이 만료된 미인증 신청 삭제 (F-005). */
    @Modifying
    @Query("delete from Subscriber s where s.status = com.gitjoop.core.subscription.SubscriberStatus.PENDING"
            + " and s.verificationExpiresAt < :now")
    int deleteExpiredPending(@Param("now") Instant now);
}
