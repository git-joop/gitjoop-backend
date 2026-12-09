package com.gitjoop.core.intro;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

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

    @Column(name = "input_tokens")
    private Integer inputTokens;

    @Column(name = "output_tokens")
    private Integer outputTokens;

    @Column(name = "cost_usd")
    private BigDecimal costUsd;

    @Column(name = "analyzed_at")
    private Instant analyzedAt;

    /** 마지막 AI 응답 본문 (F-036). 응답이 오지 않았으면 null. */
    @Column(name = "ai_raw_output")
    private String aiRawOutput;

    /** AI 실패({@link ShortReason#AI_FAILED})로 짧은 소개가 된 이유 (F-036). 그 밖에는 null. */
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

    /**
     * 짧은 소개로 바꾼다 (F-024, F-025). 분량을 {@code SHORT}로, 사유와 분석 상태를 주어진 값으로 하고 {@code updated_at}을 갱신한다.
     * 이미 짧은 소개인지는 부르는 쪽이 판단한다.
     */
    public void downgradeToShort(ShortReason reason, AnalysisStatus status, Instant now) {
        this.volume = IntroVolume.SHORT;
        this.shortReason = reason;
        this.analysisStatus = status;
        this.updatedAt = now;
    }

    /**
     * AI 실패로 짧은 소개로 바꾼다 (F-024, F-036). 분량을 {@code SHORT}, 사유를 {@link ShortReason#AI_FAILED}, 분석 상태를
     * {@link AnalysisStatus#FAILED}로 하고 실패 이유를 남긴다. 응답 본문·토큰·비용은 {@link #recordResponse}로 따로 남긴다.
     */
    public void failAnalysis(String failureReason, Instant now) {
        downgradeToShort(ShortReason.AI_FAILED, AnalysisStatus.FAILED, now);
        this.aiFailureReason = failureReason;
    }

    /**
     * 전체 소개 AI 분석 결과를 저장한다 (F-023, F-032). 분석 상태를 {@code DONE}으로 하고 {@code analyzed_at}·{@code updated_at}을
     * {@code now}로 한다. 근거를 거르고 이유를 비우는 판단(DEC-13)은 부르는 쪽이 한다.
     */
    public void recordAnalysis(
            String hook,
            String oneLiner,
            String easyExplanation,
            String reason,
            String evidenceIds,
            String detail,
            Instant now) {
        this.hook = hook;
        this.oneLiner = oneLiner;
        this.easyExplanation = easyExplanation;
        this.reason = reason;
        this.evidenceIds = evidenceIds;
        this.detail = detail;
        this.aiFailureReason = null;
        this.analysisStatus = AnalysisStatus.DONE;
        this.analyzedAt = now;
        this.updatedAt = now;
    }

    /**
     * 도착한 AI 응답의 토큰·비용과 본문을 남긴다 (F-032, F-036). 분량·분석 상태·실패 이유는 바꾸지 않는다.
     * {@code analyzed_at}·{@code updated_at}을 {@code now}로 한다.
     */
    public void recordResponse(int inputTokens, int outputTokens, BigDecimal costUsd, String rawOutput, Instant now) {
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
        this.costUsd = costUsd;
        this.aiRawOutput = rawOutput;
        this.analyzedAt = now;
        this.updatedAt = now;
    }

    /**
     * 관리 페이지 다시 분석이 성공했을 때 (F-038, 02-architecture.md §6.5). 분량을 전체 소개로(최종 분량이 있으면 그것도 전체
     * 소개로) 하고 짧은 소개 사유를 비운 뒤 {@link #recordAnalysis}와 같이 AI 글·근거를 바꾼다(분석 상태 {@code DONE}, 실패 이유
     * 비움). 응답 토큰·비용·본문은 {@link #addResponse}로 따로 남긴다.
     */
    public void recordReanalysis(
            String hook,
            String oneLiner,
            String easyExplanation,
            String reason,
            String evidenceIds,
            String detail,
            Instant now) {
        this.volume = IntroVolume.FULL;
        if (this.finalVolume != null) {
            this.finalVolume = IntroVolume.FULL;
        }
        this.shortReason = null;
        recordAnalysis(hook, oneLiner, easyExplanation, reason, evidenceIds, detail, now);
    }

    /**
     * 관리 페이지 다시 분석이 실패했을 때 (F-038). 소개 내용·분량·짧은 소개 사유·분석 상태는 그대로 두고 실패 이유만 바꾼다.
     * 응답이 왔으면 토큰·비용·본문은 {@link #addResponse}로 따로 남긴다.
     */
    public void recordReanalysisFailure(String failureReason, Instant now) {
        this.aiFailureReason = failureReason;
        this.updatedAt = now;
    }

    /**
     * 다시 분석에서 도착한 AI 응답을 남긴다 (F-032, F-036, F-038). 토큰·비용은 지금 값에 <b>더하고</b>(비어 있으면 0에서),
     * 본문은 {@code ai_raw_output}을 바꾼다. 분량·분석 상태·실패 이유는 바꾸지 않는다. {@code analyzed_at}·{@code updated_at}을
     * {@code now}로 한다. 정기 배치의 첫 응답은 {@link #recordResponse}다.
     */
    public void addResponse(int inputTokens, int outputTokens, BigDecimal costUsd, String rawOutput, Instant now) {
        this.inputTokens = (this.inputTokens == null ? 0 : this.inputTokens) + inputTokens;
        this.outputTokens = (this.outputTokens == null ? 0 : this.outputTokens) + outputTokens;
        this.costUsd = this.costUsd == null ? costUsd : this.costUsd.add(costUsd);
        this.aiRawOutput = rawOutput;
        this.analyzedAt = now;
        this.updatedAt = now;
    }

    /**
     * 메일 준비 때 지금 분량을 최종 분량으로 고정한다 (F-019, F-026). 이미 같으면 아무것도 바꾸지 않는다.
     *
     * @return 바꿨으면 true
     */
    public boolean fixFinalVolume(Instant now) {
        if (finalVolume == volume) {
            return false;
        }
        this.finalVolume = volume;
        this.updatedAt = now;
        return true;
    }

    /** 화면·메일에 쓰는 분량: 최종 분량, 아직 고정 전이면 지금 분량. */
    public IntroVolume effectiveVolume() {
        return effectiveVolume(finalVolume, volume);
    }

    /**
     * 최종 분량 대체 규칙의 유일한 자리: {@code finalVolume}이 있으면 그것, 없으면 {@code volume}.
     * 엔티티 없이 칸 값만 읽은 집계 결과({@link com.gitjoop.core.run.PublicDaySummary})도 이것을 쓴다.
     */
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
