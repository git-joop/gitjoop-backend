package com.gitjoop.core.repo;

import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.*;
import java.time.Instant;

/**
 * GitHub 상세 수집 1번 (F-021). (repo_id, run_id) 유일. 직전 상세 수집 = run_date < 오늘인 같은 레포의 최신 행.
 */
@Entity
@Table(name = "repo_detail_snapshot")
public class RepoDetailSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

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
    private String failureReason;

    @Column(name = "readme")
    private String readme;

    @Column(name = "changelog")
    private String changelog;

    @Column(name = "latest_release_tag")
    private String latestReleaseTag;

    @Column(name = "readme_diff")
    private String readmeDiff;

    @Column(name = "changelog_added")
    private String changelogAdded;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    protected RepoDetailSnapshot() {
    }

    public RepoDetailSnapshot(Repo repo, DailyRun run, DetailScope scope, boolean success, Instant fetchedAt) {
        this.repo = repo;
        this.run = run;
        this.scope = scope;
        this.success = success;
        this.fetchedAt = fetchedAt;
    }

    public Long getId() {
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

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public String getReadme() {
        return readme;
    }

    public void setReadme(String readme) {
        this.readme = readme;
    }

    public String getChangelog() {
        return changelog;
    }

    public void setChangelog(String changelog) {
        this.changelog = changelog;
    }

    public String getLatestReleaseTag() {
        return latestReleaseTag;
    }

    public void setLatestReleaseTag(String latestReleaseTag) {
        this.latestReleaseTag = latestReleaseTag;
    }

    public String getReadmeDiff() {
        return readmeDiff;
    }

    public void setReadmeDiff(String readmeDiff) {
        this.readmeDiff = readmeDiff;
    }

    public String getChangelogAdded() {
        return changelogAdded;
    }

    public void setChangelogAdded(String changelogAdded) {
        this.changelogAdded = changelogAdded;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }

    public void setFetchedAt(Instant fetchedAt) {
        this.fetchedAt = fetchedAt;
    }

}
