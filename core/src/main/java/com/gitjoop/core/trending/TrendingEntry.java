package com.gitjoop.core.trending;

import com.gitjoop.core.repo.Repo;
import jakarta.persistence.*;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "trending_entry")
public class TrendingEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "snapshot_id")
    private TrendingSnapshot snapshot;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repo_id")
    private Repo repo;

    @Column(name = "rank", nullable = false)
    private int rank;

    @Column(name = "description")
    private @Nullable String description;

    @Column(name = "language")
    private @Nullable String language;

    @Column(name = "total_stars", nullable = false)
    private int totalStars;

    @Column(name = "today_stars", nullable = false)
    private int todayStars;

    protected TrendingEntry() {}

    public TrendingEntry(
            TrendingSnapshot snapshot,
            Repo repo,
            int rank,
            @Nullable String description,
            @Nullable String language,
            int totalStars,
            int todayStars) {
        this.snapshot = snapshot;
        this.repo = repo;
        this.rank = rank;
        this.description = description;
        this.language = language;
        this.totalStars = totalStars;
        this.todayStars = todayStars;
    }

    public @Nullable Long getId() {
        return id;
    }

    public TrendingSnapshot getSnapshot() {
        return snapshot;
    }

    public void setSnapshot(TrendingSnapshot snapshot) {
        this.snapshot = snapshot;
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

    public @Nullable String getDescription() {
        return description;
    }

    public void setDescription(@Nullable String description) {
        this.description = description;
    }

    public @Nullable String getLanguage() {
        return language;
    }

    public void setLanguage(@Nullable String language) {
        this.language = language;
    }

    public int getTotalStars() {
        return totalStars;
    }

    public void setTotalStars(int totalStars) {
        this.totalStars = totalStars;
    }

    public int getTodayStars() {
        return todayStars;
    }

    public void setTodayStars(int todayStars) {
        this.todayStars = todayStars;
    }
}
