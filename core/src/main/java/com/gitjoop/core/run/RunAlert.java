package com.gitjoop.core.run;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;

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

    @Embeddable
    public record Key(
            @Column(name = "run_id", nullable = false) Long runId,

            @Column(name = "alert_key", nullable = false, length = 50)
            String alertKey)
            implements Serializable {}
}
