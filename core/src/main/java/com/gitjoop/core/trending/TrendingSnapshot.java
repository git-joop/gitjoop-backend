package com.gitjoop.core.trending;

import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.*;
import java.time.Instant;

/**
 * 그날 Trending 수집 1번. 비교 기준은 성공한 것만 (F-015).
 */
@Entity
@Table(name = "trending_snapshot")
public class TrendingSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id")
    private DailyRun run;

    @Column(name = "success", nullable = false)
    private boolean success;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "entry_count", nullable = false)
    private int entryCount;

    @Column(name = "collected_at", nullable = false)
    private Instant collectedAt;

    protected TrendingSnapshot() {
    }

    public TrendingSnapshot(DailyRun run, boolean success, int entryCount, Instant collectedAt) {
        this.run = run;
        this.success = success;
        this.entryCount = entryCount;
        this.collectedAt = collectedAt;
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

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public int getEntryCount() {
        return entryCount;
    }

    public void setEntryCount(int entryCount) {
        this.entryCount = entryCount;
    }

    public Instant getCollectedAt() {
        return collectedAt;
    }

    public void setCollectedAt(Instant collectedAt) {
        this.collectedAt = collectedAt;
    }

}
