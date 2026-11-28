package com.gitjoop.core.run;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 하루 1행. 배치 상태이자 아카이브의 "날짜별 메일" (02-architecture.md §4.1). run_date 유일.
 */
@Entity
@Table(name = "daily_run")
public class DailyRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_date", nullable = false)
    private LocalDate runDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private DailyRunStatus status;

    @Column(name = "previous_success_run_date")
    private LocalDate previousSuccessRunDate;

    @Column(name = "preview")
    private Boolean preview;

    @Column(name = "subject")
    private String subject;

    @Column(name = "preheader")
    private String preheader;

    @Column(name = "collect_started_at")
    private Instant collectStartedAt;

    @Column(name = "ready_at")
    private Instant readyAt;

    @Column(name = "send_started_at")
    private Instant sendStartedAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "send_interrupted", nullable = false)
    private boolean sendInterrupted;

    @Column(name = "ai_cost_limit_alerted_at")
    private Instant aiCostLimitAlertedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DailyRun() {
    }

    public DailyRun(LocalDate runDate, DailyRunStatus status, Instant now) {
        this.runDate = runDate;
        this.status = status;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public LocalDate getRunDate() {
        return runDate;
    }

    public void setRunDate(LocalDate runDate) {
        this.runDate = runDate;
    }

    public DailyRunStatus getStatus() {
        return status;
    }

    public void setStatus(DailyRunStatus status) {
        this.status = status;
    }

    public LocalDate getPreviousSuccessRunDate() {
        return previousSuccessRunDate;
    }

    public void setPreviousSuccessRunDate(LocalDate previousSuccessRunDate) {
        this.previousSuccessRunDate = previousSuccessRunDate;
    }

    public Boolean getPreview() {
        return preview;
    }

    public void setPreview(Boolean preview) {
        this.preview = preview;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getPreheader() {
        return preheader;
    }

    public void setPreheader(String preheader) {
        this.preheader = preheader;
    }

    public Instant getCollectStartedAt() {
        return collectStartedAt;
    }

    public void setCollectStartedAt(Instant collectStartedAt) {
        this.collectStartedAt = collectStartedAt;
    }

    public Instant getReadyAt() {
        return readyAt;
    }

    public void setReadyAt(Instant readyAt) {
        this.readyAt = readyAt;
    }

    public Instant getSendStartedAt() {
        return sendStartedAt;
    }

    public void setSendStartedAt(Instant sendStartedAt) {
        this.sendStartedAt = sendStartedAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public void setSentAt(Instant sentAt) {
        this.sentAt = sentAt;
    }

    public boolean isSendInterrupted() {
        return sendInterrupted;
    }

    public void setSendInterrupted(boolean sendInterrupted) {
        this.sendInterrupted = sendInterrupted;
    }

    public Instant getAiCostLimitAlertedAt() {
        return aiCostLimitAlertedAt;
    }

    public void setAiCostLimitAlertedAt(Instant aiCostLimitAlertedAt) {
        this.aiCostLimitAlertedAt = aiCostLimitAlertedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

}
