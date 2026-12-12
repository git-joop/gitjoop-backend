package com.gitjoop.core.repo;

import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.*;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "repo_detail_snapshot")
public class RepoDetailSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repo_id")
    private Repo repo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id")
    private DailyRun run;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false)
    private DetailScope scope;

    @Column(name = "success", nullable = false)
    private boolean success;

    @Column(name = "failure_reason")
    private @Nullable String failureReason;

    @Column(name = "readme")
    private @Nullable String readme;

    @Column(name = "changelog")
    private @Nullable String changelog;

    @Column(name = "latest_release_tag")
    private @Nullable String latestReleaseTag;

    @Column(name = "readme_diff")
    private @Nullable String readmeDiff;

    @Column(name = "changelog_added")
    private @Nullable String changelogAdded;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    protected RepoDetailSnapshot() {}

    public RepoDetailSnapshot(Repo repo, DailyRun run, DetailScope scope, boolean success, Instant fetchedAt) {
        this.repo = repo;
        this.run = run;
        this.scope = scope;
        this.success = success;
        this.fetchedAt = fetchedAt;
    }

    public @Nullable Long getId() {
        return id;
    }

    public Repo getRepo() {
        return repo;
    }

    public void setRepo(Repo repo) {
        this.repo = repo;
    }

    public DailyRun getRun() {
        return run;
    }

    public void setRun(DailyRun run) {
        this.run = run;
    }

    public DetailScope getScope() {
        return scope;
    }

    public void setScope(DetailScope scope) {
        this.scope = scope;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public @Nullable String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(@Nullable String failureReason) {
        this.failureReason = failureReason;
    }

    public @Nullable String getReadme() {
        return readme;
    }

    public void setReadme(@Nullable String readme) {
        this.readme = readme;
    }

    public @Nullable String getChangelog() {
        return changelog;
    }

    public void setChangelog(@Nullable String changelog) {
        this.changelog = changelog;
    }

    public @Nullable String getLatestReleaseTag() {
        return latestReleaseTag;
    }

    public void setLatestReleaseTag(@Nullable String latestReleaseTag) {
        this.latestReleaseTag = latestReleaseTag;
    }

    public @Nullable String getReadmeDiff() {
        return readmeDiff;
    }

    public void setReadmeDiff(@Nullable String readmeDiff) {
        this.readmeDiff = readmeDiff;
    }

    public @Nullable String getChangelogAdded() {
        return changelogAdded;
    }

    public void setChangelogAdded(@Nullable String changelogAdded) {
        this.changelogAdded = changelogAdded;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }

    public void setFetchedAt(Instant fetchedAt) {
        this.fetchedAt = fetchedAt;
    }
}
