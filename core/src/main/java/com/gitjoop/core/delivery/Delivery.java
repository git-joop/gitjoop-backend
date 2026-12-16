package com.gitjoop.core.delivery;

import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.subscription.Subscriber;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "delivery")
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id")
    private DailyRun run;

    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_kind", nullable = false)
    private RecipientKind recipientKind;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "subscriber_id")
    private Subscriber subscriber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private DeliveryStatus status;

    @Column(name = "message_id")
    private String messageId;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "sending_at")
    private Instant sendingAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Delivery() {}

    public static Delivery forSubscriber(DailyRun run, Subscriber subscriber, Instant now) {
        Delivery d = new Delivery();
        d.run = run;
        d.recipientKind = RecipientKind.SUBSCRIBER;
        d.subscriber = subscriber;
        d.status = DeliveryStatus.PENDING;
        d.createdAt = now;
        return d;
    }

    public static Delivery forOperator(DailyRun run, Instant now) {
        Delivery d = new Delivery();
        d.run = run;
        d.recipientKind = RecipientKind.OPERATOR;
        d.status = DeliveryStatus.PENDING;
        d.createdAt = now;
        return d;
    }

    public Long getId() {
        return id;
    }

    public DailyRun getRun() {
        return run;
    }

    public RecipientKind getRecipientKind() {
        return recipientKind;
    }

    public Subscriber getSubscriber() {
        return subscriber;
    }

    public DeliveryStatus getStatus() {
        return status;
    }

    public String getMessageId() {
        return messageId;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getSendingAt() {
        return sendingAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
