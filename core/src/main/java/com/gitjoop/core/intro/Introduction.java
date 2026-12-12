package com.gitjoop.core.intro;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "introduction")
public class Introduction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id")
    private DailyRun run;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repo_id")
    private Repo repo;

    @Column(name = "rank", nullable = false)
    private int rank;

    @Column(name = "previous_rank")
    private Integer previousRank;

    @Column(name = "is_top10", nullable = false)
    private boolean top10;

    @Enumerated(EnumType.STRING)
    @Column(name = "planned_volume", nullable = false)
    private IntroVolume plannedVolume;

    @Enumerated(EnumType.STRING)
    @Column(name = "volume", nullable = false)
    private IntroVolume volume;

    @Enumerated(EnumType.STRING)
    @Column(name = "final_volume")
    private IntroVolume finalVolume;

    @Enumerated(EnumType.STRING)
    @Column(name = "short_reason")
    private ShortReason shortReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "analysis_status", nullable = false)
    private AnalysisStatus analysisStatus;

    @Column(name = "hook")
    private String hook;

    @Column(name = "one_liner")
    private String oneLiner;

    @Column(name = "easy_explanation")
    private String easyExplanation;

    @Column(name = "reason")
    private String reason;

    @Column(name = "evidence_ids")
    private String evidenceIds;

    @Column(name = "evidence_text")
    private String evidenceText;

    @Column(name = "detail")
    private String detail;

    @Column(name = "detail_doc")
    private String detailDoc;

    @Column(name = "input_tokens")
    private Integer inputTokens;

    @Column(name = "output_tokens")
    private Integer outputTokens;

    @Column(name = "cost_usd")
    private BigDecimal costUsd;

    @Column(name = "analyzed_at")
    private Instant analyzedAt;

    @Column(name = "ai_raw_output")
    private String aiRawOutput;

    @Column(name = "ai_failure_reason")
    private String aiFailureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Introduction() {}

    public Introduction(DailyRun run, Repo repo, int rank, IntroVolume plannedVolume, Instant now) {
        this.run = run;
        this.repo = repo;
        this.rank = rank;
        this.plannedVolume = plannedVolume;
        this.volume = plannedVolume;
        this.analysisStatus = plannedVolume == IntroVolume.SHORT ? AnalysisStatus.NOT_REQUIRED : AnalysisStatus.PENDING;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void downgradeToShort(ShortReason reason, AnalysisStatus status, Instant now) {
        this.volume = IntroVolume.SHORT;
        this.shortReason = reason;
        this.analysisStatus = status;
        this.updatedAt = now;
    }

    public void failAnalysis(String failureReason, Instant now) {
        downgradeToShort(ShortReason.AI_FAILED, AnalysisStatus.FAILED, now);
        this.aiFailureReason = failureReason;
    }

    public void recordAnalysis(
            String hook,
            String oneLiner,
            String easyExplanation,
            String reason,
            String evidenceIds,
            String detailDoc,
            Instant now) {
        this.hook = hook;
        this.oneLiner = oneLiner;
        this.easyExplanation = easyExplanation;
        this.reason = reason;
        this.evidenceIds = evidenceIds;
        this.detailDoc = detailDoc;
        this.aiFailureReason = null;
        this.analysisStatus = AnalysisStatus.DONE;
        this.analyzedAt = now;
        this.updatedAt = now;
    }

    public void recordResponse(int inputTokens, int outputTokens, BigDecimal costUsd, String rawOutput, Instant now) {
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
        this.costUsd = costUsd;
        this.aiRawOutput = rawOutput;
        this.analyzedAt = now;
        this.updatedAt = now;
    }

    public void recordReanalysis(
            String hook,
            String oneLiner,
            String easyExplanation,
            String reason,
            String evidenceIds,
            String detailDoc,
            Instant now) {
        this.volume = IntroVolume.FULL;
        if (this.finalVolume != null) {
            this.finalVolume = IntroVolume.FULL;
        }
        this.shortReason = null;
        recordAnalysis(hook, oneLiner, easyExplanation, reason, evidenceIds, detailDoc, now);
    }

    public void recordReanalysisFailure(String failureReason, Instant now) {
        this.aiFailureReason = failureReason;
        this.updatedAt = now;
    }

    public void addResponse(int inputTokens, int outputTokens, BigDecimal costUsd, String rawOutput, Instant now) {
        this.inputTokens = (this.inputTokens == null ? 0 : this.inputTokens) + inputTokens;
        this.outputTokens = (this.outputTokens == null ? 0 : this.outputTokens) + outputTokens;
        this.costUsd = this.costUsd == null ? costUsd : this.costUsd.add(costUsd);
        this.aiRawOutput = rawOutput;
        this.analyzedAt = now;
        this.updatedAt = now;
    }

    public boolean fixFinalVolume(Instant now) {
        if (finalVolume == volume) {
            return false;
        }
        this.finalVolume = volume;
        this.updatedAt = now;
        return true;
    }

    public IntroVolume effectiveVolume() {
        return effectiveVolume(finalVolume, volume);
    }

    public static IntroVolume effectiveVolume(IntroVolume finalVolume, IntroVolume volume) {
        return finalVolume != null ? finalVolume : volume;
    }

    public Long getId() {
        return id;
    }

    public DailyRun getRun() {
        return run;
    }

    public Repo getRepo() {
        return repo;
    }

    public int getRank() {
        return rank;
    }

    public Integer getPreviousRank() {
        return previousRank;
    }

    public void setPreviousRank(Integer previousRank) {
        this.previousRank = previousRank;
    }

    public boolean isTop10() {
        return top10;
    }

    public void setTop10(boolean top10) {
        this.top10 = top10;
    }

    public IntroVolume getPlannedVolume() {
        return plannedVolume;
    }

    public IntroVolume getVolume() {
        return volume;
    }

    public void setVolume(IntroVolume volume) {
        this.volume = volume;
    }

    public IntroVolume getFinalVolume() {
        return finalVolume;
    }

    public void setFinalVolume(IntroVolume finalVolume) {
        this.finalVolume = finalVolume;
    }

    public ShortReason getShortReason() {
        return shortReason;
    }

    public void setShortReason(ShortReason shortReason) {
        this.shortReason = shortReason;
    }

    public AnalysisStatus getAnalysisStatus() {
        return analysisStatus;
    }

    public void setAnalysisStatus(AnalysisStatus analysisStatus) {
        this.analysisStatus = analysisStatus;
    }

    public String getHook() {
        return hook;
    }

    public void setHook(String hook) {
        this.hook = hook;
    }

    public String getOneLiner() {
        return oneLiner;
    }

    public void setOneLiner(String oneLiner) {
        this.oneLiner = oneLiner;
    }

    public String getEasyExplanation() {
        return easyExplanation;
    }

    public void setEasyExplanation(String easyExplanation) {
        this.easyExplanation = easyExplanation;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getEvidenceIds() {
        return evidenceIds;
    }

    public void setEvidenceIds(String evidenceIds) {
        this.evidenceIds = evidenceIds;
    }

    public String getEvidenceText() {
        return evidenceText;
    }

    public void setEvidenceText(String evidenceText) {
        this.evidenceText = evidenceText;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }

    public String getDetailDoc() {
        return detailDoc;
    }

    public Integer getInputTokens() {
        return inputTokens;
    }

    public void setInputTokens(Integer inputTokens) {
        this.inputTokens = inputTokens;
    }

    public Integer getOutputTokens() {
        return outputTokens;
    }

    public void setOutputTokens(Integer outputTokens) {
        this.outputTokens = outputTokens;
    }

    public BigDecimal getCostUsd() {
        return costUsd;
    }

    public void setCostUsd(BigDecimal costUsd) {
        this.costUsd = costUsd;
    }

    public Instant getAnalyzedAt() {
        return analyzedAt;
    }

    public void setAnalyzedAt(Instant analyzedAt) {
        this.analyzedAt = analyzedAt;
    }

    public String getAiRawOutput() {
        return aiRawOutput;
    }

    public String getAiFailureReason() {
        return aiFailureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
