package com.gitjoop.core.ops;

import jakarta.persistence.*;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "daily_ops_stat")
public class DailyOpsStat {

    @Id
    @Column(name = "stat_date", nullable = false)
    private LocalDate statDate;

    @Column(name = "active_subscribers")
    private @Nullable Integer activeSubscribers;

    @Column(name = "new_subscribers")
    private @Nullable Integer newSubscribers;

    @Column(name = "left_subscribers")
    private @Nullable Integer leftSubscribers;

    @Column(name = "send_failures")
    private @Nullable Integer sendFailures;

    @Column(name = "empty_searches")
    private @Nullable Integer emptySearches;

    protected DailyOpsStat() {}

    public LocalDate getStatDate() {
        return statDate;
    }

    public @Nullable Integer getActiveSubscribers() {
        return activeSubscribers;
    }

    public @Nullable Integer getNewSubscribers() {
        return newSubscribers;
    }

    public @Nullable Integer getLeftSubscribers() {
        return leftSubscribers;
    }

    public @Nullable Integer getSendFailures() {
        return sendFailures;
    }

    public @Nullable Integer getEmptySearches() {
        return emptySearches;
    }
}
