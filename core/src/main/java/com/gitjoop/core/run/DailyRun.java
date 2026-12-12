package com.gitjoop.core.run;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "daily_run")
public class DailyRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "run_date", nullable = false)
    private LocalDate runDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private DailyRunStatus status;

    @Column(name = "previous_success_run_date")
    private @Nullable LocalDate previousSuccessRunDate;

    @Column(name = "preview")
    private @Nullable Boolean preview;

    @Column(name = "subject")
    private @Nullable String subject;

    @Column(name = "preheader")
    private @Nullable String preheader;

    @Column(name = "collect_started_at")
    private @Nullable Instant collectStartedAt;

    @Column(name = "ready_at")
    private @Nullable Instant readyAt;

    @Column(name = "send_started_at")
    private @Nullable Instant sendStartedAt;

    @Column(name = "sent_at")
    private @Nullable Instant sentAt;

    @Column(name = "send_interrupted", nullable = false)
    private boolean sendInterrupted;

    @Column(name = "ai_cost_limit_alerted_at")
    private @Nullable Instant aiCostLimitAlertedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DailyRun() {}

    public DailyRun(LocalDate runDate, DailyRunStatus status, Instant now) {
        this.runDate = runDate;
        this.status = status;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public @Nullable Long getId() {
        return id;
    }

    public LocalDate getRunDate() {
        return runDate;
    }

    public DailyRunStatus getStatus() {
        return status;
    }

    public void setStatus(DailyRunStatus status) {
        this.status = status;
    }

    public @Nullable LocalDate getPreviousSuccessRunDate() {
        return previousSuccessRunDate;
    }

    public void setPreviousSuccessRunDate(@Nullable LocalDate previousSuccessRunDate) {
        this.previousSuccessRunDate = previousSuccessRunDate;
    }

    public @Nullable Boolean getPreview() {
        return preview;
    }

    public void setPreview(@Nullable Boolean preview) {
        this.preview = preview;
    }

    public @Nullable String getSubject() {
        return subject;
    }

    public void setSubject(@Nullable String subject) {
        this.subject = subject;
    }

    public @Nullable String getPreheader() {
        return preheader;
    }

    public void setPreheader(@Nullable String preheader) {
        this.preheader = preheader;
    }

    public @Nullable Instant getCollectStartedAt() {
        return collectStartedAt;
    }

    public void setCollectStartedAt(@Nullable Instant collectStartedAt) {
        this.collectStartedAt = collectStartedAt;
    }

    public @Nullable Instant getReadyAt() {
        return readyAt;
    }

    public void setReadyAt(@Nullable Instant readyAt) {
        this.readyAt = readyAt;
    }

    public @Nullable Instant getSendStartedAt() {
        return sendStartedAt;
    }

    public void setSendStartedAt(@Nullable Instant sendStartedAt) {
        this.sendStartedAt = sendStartedAt;
    }

    public @Nullable Instant getSentAt() {
        return sentAt;
    }

    public void setSentAt(@Nullable Instant sentAt) {
        this.sentAt = sentAt;
    }

    public boolean isSendInterrupted() {
        return sendInterrupted;
    }

    public void setSendInterrupted(boolean sendInterrupted) {
        this.sendInterrupted = sendInterrupted;
    }

    public @Nullable Instant getAiCostLimitAlertedAt() {
        return aiCostLimitAlertedAt;
    }

    public void setAiCostLimitAlertedAt(@Nullable Instant aiCostLimitAlertedAt) {
        this.aiCostLimitAlertedAt = aiCostLimitAlertedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
