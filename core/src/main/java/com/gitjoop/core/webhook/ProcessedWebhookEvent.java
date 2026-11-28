package com.gitjoop.core.webhook;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 처리한 웹훅 이벤트 ID 기록. 같은 이벤트가 두 번 와도 한 번만 처리한다 (02-architecture.md §4.1, F-028).
 * 웹훅 원문·이메일 주소는 저장하지 않는다 (§4.3).
 */
@Entity
@Table(name = "processed_webhook_event")
public class ProcessedWebhookEvent {

    /** 웹훅 이벤트 ID (Resend 웹훅의 svix-id). */
    @Id
    @Column(name = "event_id", nullable = false)
    private String eventId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    protected ProcessedWebhookEvent() {
    }

    public ProcessedWebhookEvent(String eventId, String eventType, Instant processedAt) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.processedAt = processedAt;
    }

    public String getEventId() {
        return eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}
