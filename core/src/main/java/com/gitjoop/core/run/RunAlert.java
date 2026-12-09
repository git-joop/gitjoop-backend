package com.gitjoop.core.run;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;

/**
 * 하루 1통 운영자 알림을 보냈다는 기록 (02-architecture.md §2.4·§4.1, DEC-26, BE-031). 기본 키 {@code (run_id, alert_key)}.
 * 키는 {@code ALL_SHORT}, {@code STEP_FAILED:{상태}}. 행은 {@link RunAlertRepository#markIfAbsent}로만 만든다.
 */
@Entity
@Table(name = "run_alert")
public class RunAlert {

    @EmbeddedId
    private Key id;

    @Column(name = "alerted_at", nullable = false)
    private Instant alertedAt;

    protected RunAlert() {}

    public Key getId() {
        return id;
    }

    public Instant getAlertedAt() {
        return alertedAt;
    }

    /** 기본 키 {@code (run_id, alert_key)}. */
    @Embeddable
    public record Key(
            @Column(name = "run_id", nullable = false) Long runId,

            @Column(name = "alert_key", nullable = false, length = 50)
            String alertKey)
            implements Serializable {}
}
