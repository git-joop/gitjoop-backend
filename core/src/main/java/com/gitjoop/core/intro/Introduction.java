package com.gitjoop.core.intro;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "introduction")
public class Introduction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id")
    private DailyRun run;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repo_id")
    private Repo repo;

    @Column(name = "rank", nullable = false)
    private int rank;

    @Column(name = "previous_rank")
    private @Nullable Integer previousRank;

    @Column(name = "is_top10", nullable = false)
    private boolean top10;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_kind", nullable = false)
    private EntryKind entryKind;

    @Column(name = "streak_start_date", nullable = false)
    private LocalDate streakStartDate;

    @Column(name = "return_count")
    private @Nullable Integer returnCount;

    @Column(name = "last_intro_date")
    private @Nullable LocalDate lastIntroDate;

    @Column(name = "new_release_tag")
    private @Nullable String newReleaseTag;

    @Enumerated(EnumType.STRING)
    @Column(name = "planned_volume", nullable = false)
    private IntroVolume plannedVolume;

    @Enumerated(EnumType.STRING)
    @Column(name = "volume", nullable = false)
    private IntroVolume volume;

    @Enumerated(EnumType.STRING)
    @Column(name = "final_volume")
    private @Nullable IntroVolume finalVolume;

    @Enumerated(EnumType.STRING)
    @Column(name = "short_reason")
    private @Nullable ShortReason shortReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "analysis_status", nullable = false)
    private AnalysisStatus analysisStatus;

    @Column(name = "hook")
    private @Nullable String hook;

    @Column(name = "label")
    private @Nullable String label;

    @Column(name = "one_liner")
    private @Nullable String oneLiner;

    @Column(name = "easy_explanation")
    private @Nullable String easyExplanation;

    @Column(name = "reason")
    private @Nullable String reason;

    @Column(name = "evidence_ids")
    private @Nullable String evidenceIds;

    @Column(name = "evidence_text")
    private @Nullable String evidenceText;

    @Column(name = "detail")
    private @Nullable String detail;

    @Column(name = "detail_doc")
    private @Nullable String detailDoc;

    @Column(name = "input_tokens")
    private @Nullable Integer inputTokens;

    @Column(name = "output_tokens")
    private @Nullable Integer outputTokens;

    @Column(name = "cost_usd")
    private @Nullable BigDecimal costUsd;

    @Column(name = "analyzed_at")
    private @Nullable Instant analyzedAt;

    @Column(name = "ai_raw_output")
    private @Nullable String aiRawOutput;

    @Column(name = "ai_failure_reason")
    private @Nullable String aiFailureReason;

    @Column(name = "ai_model")
    private @Nullable String aiModel;

    @Column(name = "refusal_model")
    private @Nullable String refusalModel;

    @Column(name = "refusal_category")
    private @Nullable String refusalCategory;

    @Column(name = "refusal_explanation")
    private @Nullable String refusalExplanation;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Introduction() {}

    public Introduction(DailyRun run, Repo repo, int rank, IntroVolume plannedVolume, Instant now) {
        this.run = run;
        this.repo = repo;
        this.rank = rank;
        this.entryKind = EntryKind.FIRST;
        this.streakStartDate = run.getRunDate();
        this.plannedVolume = plannedVolume;
        this.volume = plannedVolume;
        this.analysisStatus = switch (plannedVolume) {
            case FULL, RETURN -> AnalysisStatus.PENDING;
            case LINE, SHORT -> AnalysisStatus.NOT_REQUIRED;
        };
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void recordEntry(
            EntryKind entryKind,
            LocalDate streakStartDate,
            @Nullable Integer returnCount,
            @Nullable LocalDate lastIntroDate) {
        this.entryKind = entryKind;
        this.streakStartDate = streakStartDate;
        this.returnCount = returnCount;
        this.lastIntroDate = lastIntroDate;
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
            @Nullable String label,
            String oneLiner,
            String easyExplanation,
            @Nullable String reason,
            String evidenceIds,
            String detailDoc,
            Instant now) {
        this.hook = hook;
        this.label = label;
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

    public void recordReturnAnalysis(
            String hook,
            @Nullable String label,
            @Nullable String oneLiner,
            @Nullable String reason,
            String evidenceIds,
            Instant now) {
        this.hook = hook;
        this.label = label;
        this.oneLiner = oneLiner;
        this.easyExplanation = null;
        this.reason = reason;
        this.evidenceIds = evidenceIds;
        this.detailDoc = null;
        this.aiFailureReason = null;
        this.analysisStatus = AnalysisStatus.DONE;
        this.analyzedAt = now;
        this.updatedAt = now;
    }

    public void recordNoChange(@Nullable String label, @Nullable String oneLiner, Instant now) {
        this.label = label;
        this.oneLiner = oneLiner;
        this.hook = null;
        this.reason = null;
        this.analysisStatus = AnalysisStatus.NO_CHANGE;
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
            @Nullable String label,
            String oneLiner,
            String easyExplanation,
            @Nullable String reason,
            String evidenceIds,
            String detailDoc,
            Instant now) {
        this.volume = IntroVolume.FULL;
        if (this.finalVolume != null) {
            this.finalVolume = IntroVolume.FULL;
        }
        this.shortReason = null;
        recordAnalysis(hook, label, oneLiner, easyExplanation, reason, evidenceIds, detailDoc, now);
    }

    public void recordReturnReanalysis(
            String hook,
            @Nullable String label,
            @Nullable String oneLiner,
            @Nullable String reason,
            String evidenceIds,
            Instant now) {
        this.volume = IntroVolume.RETURN;
        if (this.finalVolume != null) {
            this.finalVolume = IntroVolume.RETURN;
        }
        this.shortReason = null;
        recordReturnAnalysis(hook, label, oneLiner, reason, evidenceIds, now);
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

    public void recordModel(
            String aiModel,
            @Nullable String refusalModel,
            @Nullable String refusalCategory,
            @Nullable String refusalExplanation) {
        this.aiModel = aiModel;
        this.refusalModel = refusalModel;
        this.refusalCategory = refusalCategory;
        this.refusalExplanation = refusalExplanation;
    }

    public void clearRefusal() {
        this.refusalModel = null;
        this.refusalCategory = null;
        this.refusalExplanation = null;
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

    public static IntroVolume effectiveVolume(@Nullable IntroVolume finalVolume, IntroVolume volume) {
        return finalVolume != null ? finalVolume : volume;
    }

    public @Nullable Long getId() {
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

    public @Nullable Integer getPreviousRank() {
        return previousRank;
    }

    public void setPreviousRank(@Nullable Integer previousRank) {
        this.previousRank = previousRank;
    }

    public boolean isTop10() {
        return top10;
    }

    public void setTop10(boolean top10) {
        this.top10 = top10;
    }

    public EntryKind getEntryKind() {
        return entryKind;
    }

    public LocalDate getStreakStartDate() {
        return streakStartDate;
    }

    public @Nullable Integer getReturnCount() {
        return returnCount;
    }

    public @Nullable LocalDate getLastIntroDate() {
        return lastIntroDate;
    }

    public @Nullable String getNewReleaseTag() {
        return newReleaseTag;
    }

    public void setNewReleaseTag(@Nullable String newReleaseTag) {
        this.newReleaseTag = newReleaseTag;
    }

    public IntroVolume getPlannedVolume() {
        return plannedVolume;
    }

    public IntroVolume getVolume() {
        return volume;
    }

    public @Nullable IntroVolume getFinalVolume() {
        return finalVolume;
    }

    public @Nullable ShortReason getShortReason() {
        return shortReason;
    }

    public AnalysisStatus getAnalysisStatus() {
        return analysisStatus;
    }

    public @Nullable String getHook() {
        return hook;
    }

    public @Nullable String getLabel() {
        return label;
    }

    public @Nullable String getOneLiner() {
        return oneLiner;
    }

    public @Nullable String getEasyExplanation() {
        return easyExplanation;
    }

    public @Nullable String getReason() {
        return reason;
    }

    public @Nullable String getEvidenceIds() {
        return evidenceIds;
    }

    public @Nullable String getEvidenceText() {
        return evidenceText;
    }

    public @Nullable String getDetail() {
        return detail;
    }

    public @Nullable String getDetailDoc() {
        return detailDoc;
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

    public @Nullable Instant getAnalyzedAt() {
        return analyzedAt;
    }

    public @Nullable String getAiRawOutput() {
        return aiRawOutput;
    }

    public @Nullable String getAiFailureReason() {
        return aiFailureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public @Nullable String getAiModel() {
        return aiModel;
    }

    public @Nullable String getRefusalModel() {
        return refusalModel;
    }

    public @Nullable String getRefusalCategory() {
        return refusalCategory;
    }

    public @Nullable String getRefusalExplanation() {
        return refusalExplanation;
    }
}
