package com.gitjoop.core.delivery;

import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.subscription.Subscriber;
import jakarta.persistence.*;
import java.time.Instant;

/**
 * 하루 × 수신자 1행 (F-006). (run_id, subscriber_id) 유일, 운영자(미리보기) 행은 run마다 1개.
 * 구독자 삭제 시 함께 삭제 (DB on delete cascade). 이메일 주소는 저장하지 않는다.
 */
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

    protected Delivery() {
    }

    /** 구독자에게 보내는 발송 행. */
    public static Delivery forSubscriber(DailyRun run, Subscriber subscriber, Instant now) {
        Delivery d = new Delivery();
        d.run = run;
        d.recipientKind = RecipientKind.SUBSCRIBER;
        d.subscriber = subscriber;
        d.status = DeliveryStatus.PENDING;
        d.createdAt = now;
        return d;
    }

    /** 미리보기 모드에서 운영자 주소로 보내는 발송 행 (run마다 1개). */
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

    public void setRun(DailyRun run) {
        this.run = run;
    }

    public RecipientKind getRecipientKind() {
        return recipientKind;
    }

    public void setRecipientKind(RecipientKind recipientKind) {
        this.recipientKind = recipientKind;
    }

    public Subscriber getSubscriber() {
        return subscriber;
    }

    public void setSubscriber(Subscriber subscriber) {
        this.subscriber = subscriber;
    }

    public DeliveryStatus getStatus() {
        return status;
    }

    public void setStatus(DeliveryStatus status) {
        this.status = status;
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public Instant getSendingAt() {
        return sendingAt;
    }

    public void setSendingAt(Instant sendingAt) {
        this.sendingAt = sendingAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public void setSentAt(Instant sentAt) {
        this.sentAt = sentAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

}
