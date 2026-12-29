package com.gitjoop.batch.schedule;

import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.log.LogSafe;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

public class InquiryCleanup {

    private static final Logger log = LoggerFactory.getLogger(InquiryCleanup.class);

    private final InquiryService inquiries;

    public InquiryCleanup(InquiryService inquiries) {
        this.inquiries = inquiries;
    }

    @Scheduled(fixedDelayString = "${gitjoop.schedule.inquiry-cleanup-interval:1h}")
    public void cleanup() {
        try {
            inquiries.deleteExpired();
        } catch (RuntimeException e) {
            log.error("1년 지난 문의 정리 실패: {}", LogSafe.describe(e));
        }
    }
}
