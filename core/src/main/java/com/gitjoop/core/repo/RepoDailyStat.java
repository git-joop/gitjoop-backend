package com.gitjoop.core.repo;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "repo_daily_stat")
public class RepoDailyStat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repo_id")
    private Repo repo;

    @Column(name = "stat_date", nullable = false)
    private LocalDate statDate;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    @Column(name = "stars", nullable = false)
    private int stars;

    @Column(name = "forks", nullable = false)
    private int forks;

    @Column(name = "open_issues", nullable = false)
    private int openIssues;

    @Column(name = "pushed_at")
    private @Nullable Instant pushedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "topics", nullable = false)
    private List<String> topics;

    protected RepoDailyStat() {}

    public RepoDailyStat(
            Repo repo,
            LocalDate statDate,
            Instant fetchedAt,
            int stars,
            int forks,
            int openIssues,
            @Nullable Instant pushedAt,
            List<String> topics) {
        this.repo = repo;
        this.statDate = statDate;
        this.fetchedAt = fetchedAt;
        this.stars = stars;
        this.forks = forks;
        this.openIssues = openIssues;
        this.pushedAt = pushedAt;
        this.topics = List.copyOf(topics);
    }

    public @Nullable Long getId() {
        return id;
    }

    public Repo getRepo() {
        return repo;
    }

    public LocalDate getStatDate() {
        return statDate;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }

    public int getStars() {
        return stars;
    }

    public int getForks() {
        return forks;
    }

    public int getOpenIssues() {
        return openIssues;
    }

    public @Nullable Instant getPushedAt() {
        return pushedAt;
    }

    public List<String> getTopics() {
        return List.copyOf(topics);
    }
}
