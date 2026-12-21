package com.gitjoop.core.describe;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "repo_description_call")
public class RepoDescriptionCall {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "repo_id", nullable = false)
    private long repoId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false)
    private DescriptionCallKind kind;

    @Column(name = "call_date", nullable = false)
    private LocalDate callDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private DescriptionCallStatus status;

    @Column(name = "affects")
    private @Nullable Boolean affects;

    @Column(name = "judge_reason")
    private @Nullable String judgeReason;

    @Column(name = "description_id")
    private @Nullable Long descriptionId;

    @Column(name = "snapshot_id")
    private @Nullable Long snapshotId;

    @Column(name = "model")
    private @Nullable String model;

    @Column(name = "input_tokens")
    private @Nullable Integer inputTokens;

    @Column(name = "output_tokens")
    private @Nullable Integer outputTokens;

    @Column(name = "cost_usd")
    private @Nullable BigDecimal costUsd;

    @Column(name = "ai_raw_output")
    private @Nullable String aiRawOutput;

    @Column(name = "failure_reason")
    private @Nullable String failureReason;

    @Column(name = "refused", nullable = false)
    private boolean refused;

    @Column(name = "refusal_category")
    private @Nullable String refusalCategory;

    @Column(name = "refusal_explanation")
    private @Nullable String refusalExplanation;

    @Column(name = "fallback", nullable = false)
    private boolean fallback;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RepoDescriptionCall() {}

    public RepoDescriptionCall(
            long repoId,
            DescriptionCallKind kind,
            LocalDate callDate,
            DescriptionCallStatus status,
            @Nullable Long snapshotId,
            Instant now) {
        this.repoId = repoId;
        this.kind = kind;
        this.callDate = callDate;
        this.status = status;
        this.snapshotId = snapshotId;
        this.createdAt = now;
    }

    public void recordResponse(
            String model, long inputTokens, long outputTokens, BigDecimal costUsd, String rawOutput) {
        this.model = model;
        this.inputTokens = Math.toIntExact(inputTokens);
        this.outputTokens = Math.toIntExact(outputTokens);
        this.costUsd = costUsd;
        this.aiRawOutput = rawOutput;
    }

    public void recordRefusal(@Nullable String category, @Nullable String explanation) {
        this.refused = true;
        this.refusalCategory = category;
        this.refusalExplanation = explanation;
    }

    public void markFallback() {
        this.fallback = true;
    }

    public void markFallbackSkipped(String fallbackModel) {
        this.fallback = true;
        this.model = fallbackModel;
    }

    public void recordJudgement(boolean affects, @Nullable String reason) {
        this.affects = affects;
        this.judgeReason = reason;
    }

    public void setDescriptionId(@Nullable Long descriptionId) {
        this.descriptionId = descriptionId;
    }

    public void setFailureReason(@Nullable String failureReason) {
        this.failureReason = failureReason;
    }

    public @Nullable Long getId() {
        return id;
    }

    public long getRepoId() {
        return repoId;
    }

    public DescriptionCallKind getKind() {
        return kind;
    }

    public LocalDate getCallDate() {
        return callDate;
    }

    public DescriptionCallStatus getStatus() {
        return status;
    }

    public @Nullable Boolean getAffects() {
        return affects;
    }

    public @Nullable String getJudgeReason() {
        return judgeReason;
    }

    public @Nullable Long getDescriptionId() {
        return descriptionId;
    }

    public @Nullable Long getSnapshotId() {
        return snapshotId;
    }

    public @Nullable String getModel() {
        return model;
    }

    public @Nullable Integer getInputTokens() {
        return inputTokens;
    }

    public @Nullable Integer getOutputTokens() {
        return outputTokens;
    }

    public @Nullable BigDecimal getCostUsd() {
        return costUsd;
    }

    public @Nullable String getAiRawOutput() {
        return aiRawOutput;
    }

    public @Nullable String getFailureReason() {
        return failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isRefused() {
        return refused;
    }

    public @Nullable String getRefusalCategory() {
        return refusalCategory;
    }

    public @Nullable String getRefusalExplanation() {
        return refusalExplanation;
    }

    public boolean isFallback() {
        return fallback;
    }
}
