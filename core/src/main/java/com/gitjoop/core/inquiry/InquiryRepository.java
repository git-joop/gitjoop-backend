package com.gitjoop.core.inquiry;

import com.gitjoop.core.view.InquiryKind;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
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

    long countByCheckedAtIsNull();

    long countByKind(InquiryKind kind);

    List<Inquiry> findAllByOrderByIdDesc(Pageable page);

    List<Inquiry> findByCheckedAtIsNullOrderByIdDesc(Pageable page);

    List<Inquiry> findByKindOrderByIdDesc(InquiryKind kind, Pageable page);

    @Modifying
    @Query("update Inquiry i set i.checkedAt = coalesce(i.checkedAt, :at) where i.id = :id")
    int markChecked(@Param("id") long id, @Param("at") Instant at);

    @Modifying
    @Query("update Inquiry i set i.checkedAt = null where i.id = :id")
    int clearChecked(@Param("id") long id);
}
