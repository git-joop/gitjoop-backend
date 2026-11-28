package com.gitjoop.core.intro;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 그날 소개한 레포 1개 = 소개 이력 (F-026). (run_id, repo_id) 유일.
 */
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

    @Column(name = "is_new_entry", nullable = false)
    private boolean newEntry;

    @Column(name = "is_reentry", nullable = false)
    private boolean reentry;

    @Column(name = "top10_streak_days", nullable = false)
    private int top10StreakDays;

    @Column(name = "already_introduced", nullable = false)
    private boolean alreadyIntroduced;

    @Column(name = "prev_appearance_start")
    private LocalDate prevAppearanceStart;

    @Column(name = "prev_appearance_end")
    private LocalDate prevAppearanceEnd;

    @Column(name = "prev_best_rank")
    private Integer prevBestRank;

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

    @Column(name = "change_summary")
    private String changeSummary;

    @Column(name = "input_tokens")
    private Integer inputTokens;

    @Column(name = "output_tokens")
    private Integer outputTokens;

    @Column(name = "cost_usd")
    private BigDecimal costUsd;

    @Column(name = "analyzed_at")
    private Instant analyzedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Introduction() {
    }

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

    public Long getId() {
        return id;
    }

    public DailyRun getRun() {
        return run;
    }

    public void setRun(DailyRun run) {
        this.run = run;
    }

    public Repo getRepo() {
        return repo;
    }

    public void setRepo(Repo repo) {
        this.repo = repo;
    }

    public int getRank() {
        return rank;
    }

    public void setRank(int rank) {
        this.rank = rank;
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

    public boolean isNewEntry() {
        return newEntry;
    }

    public void setNewEntry(boolean newEntry) {
        this.newEntry = newEntry;
    }

    public boolean isReentry() {
        return reentry;
    }

    public void setReentry(boolean reentry) {
        this.reentry = reentry;
    }

    public int getTop10StreakDays() {
        return top10StreakDays;
    }

    public void setTop10StreakDays(int top10StreakDays) {
        this.top10StreakDays = top10StreakDays;
    }

    public boolean isAlreadyIntroduced() {
        return alreadyIntroduced;
    }

    public void setAlreadyIntroduced(boolean alreadyIntroduced) {
        this.alreadyIntroduced = alreadyIntroduced;
    }

    public LocalDate getPrevAppearanceStart() {
        return prevAppearanceStart;
    }

    public void setPrevAppearanceStart(LocalDate prevAppearanceStart) {
        this.prevAppearanceStart = prevAppearanceStart;
    }

    public LocalDate getPrevAppearanceEnd() {
        return prevAppearanceEnd;
    }

    public void setPrevAppearanceEnd(LocalDate prevAppearanceEnd) {
        this.prevAppearanceEnd = prevAppearanceEnd;
    }

    public Integer getPrevBestRank() {
        return prevBestRank;
    }

    public void setPrevBestRank(Integer prevBestRank) {
        this.prevBestRank = prevBestRank;
    }

    public IntroVolume getPlannedVolume() {
        return plannedVolume;
    }

    public void setPlannedVolume(IntroVolume plannedVolume) {
        this.plannedVolume = plannedVolume;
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

    public String getChangeSummary() {
        return changeSummary;
    }

    public void setChangeSummary(String changeSummary) {
        this.changeSummary = changeSummary;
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
