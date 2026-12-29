package com.gitjoop.core.inquiry;

import com.gitjoop.core.view.InquiryKind;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InquiryRepository extends JpaRepository<Inquiry, Long> {

    boolean existsByKindAndContentAndReceivedAtAfter(InquiryKind kind, String content, Instant after);

    long countByReceivedAtAfter(Instant after);

    long countByReceivedAtGreaterThanEqual(Instant from);

    @Modifying
    @Query("delete from Inquiry i where i.receivedAt < :before")
    int deleteReceivedBefore(@Param("before") Instant before);
}
