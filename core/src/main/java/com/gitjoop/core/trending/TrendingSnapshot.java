package com.gitjoop.core.trending;

import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.*;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "trending_snapshot")
public class TrendingSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id")
    private DailyRun run;

    @Enumerated(EnumType.STRING)
    @Column(name = "period", nullable = false)
    private TrendingPeriod period;

    @Column(name = "success", nullable = false)
    private boolean success;

    @Column(name = "failure_reason")
    private @Nullable String failureReason;

    @Column(name = "entry_count", nullable = false)
    private int entryCount;

    @Column(name = "collected_at", nullable = false)
    private Instant collectedAt;

    protected TrendingSnapshot() {}

    public TrendingSnapshot(DailyRun run, boolean success, int entryCount, Instant collectedAt) {
        this(run, TrendingPeriod.DAILY, success, entryCount, collectedAt);
    }

    public TrendingSnapshot(DailyRun run, TrendingPeriod period, boolean success, int entryCount, Instant collectedAt) {
        this.run = run;
        this.period = period;
        this.success = success;
        this.entryCount = entryCount;
        this.collectedAt = collectedAt;
    }

    public @Nullable Long getId() {
        return id;
    }

    public DailyRun getRun() {
        return run;
    }

    public TrendingPeriod getPeriod() {
        return period;
    }

    public boolean isSuccess() {
        return success;
    }

    public @Nullable String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(@Nullable String failureReason) {
        this.failureReason = failureReason;
    }

    public int getEntryCount() {
        return entryCount;
    }

    public Instant getCollectedAt() {
        return collectedAt;
    }
}
