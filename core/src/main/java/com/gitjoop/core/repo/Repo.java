package com.gitjoop.core.repo;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "repository")
public class Repo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "owner", nullable = false)
    private String owner;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "first_seen_date", nullable = false)
    private LocalDate firstSeenDate;

    @Column(name = "github_created_at")
    private @Nullable Instant githubCreatedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "github_node_id")
    private @Nullable String githubNodeId;

    @Column(name = "stars")
    private @Nullable Integer stars;

    @Column(name = "license_spdx")
    private @Nullable String licenseSpdx;

    @Column(name = "license_name")
    private @Nullable String licenseName;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "topics")
    private @Nullable List<String> topics;

    @Column(name = "language")
    private @Nullable String language;

    @Column(name = "github_description")
    private @Nullable String githubDescription;

    @Column(name = "info_date")
    private @Nullable LocalDate infoDate;

    @Column(name = "info_fail_streak", nullable = false)
    private int infoFailStreak;

    protected Repo() {}

    public Repo(String owner, String name, LocalDate firstSeenDate, Instant now) {
        this.owner = owner;
        this.name = name;
        this.firstSeenDate = firstSeenDate;
        this.fullName = owner + "/" + name;
        this.createdAt = now;
    }

    public @Nullable Long getId() {
        return id;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public LocalDate getFirstSeenDate() {
        return firstSeenDate;
    }

    public void setFirstSeenDate(LocalDate firstSeenDate) {
        this.firstSeenDate = firstSeenDate;
    }

    public @Nullable Instant getGithubCreatedAt() {
        return githubCreatedAt;
    }

    public void setGithubCreatedAt(@Nullable Instant githubCreatedAt) {
        this.githubCreatedAt = githubCreatedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public @Nullable String getGithubNodeId() {
        return githubNodeId;
    }

    public void setGithubNodeId(@Nullable String githubNodeId) {
        this.githubNodeId = githubNodeId;
    }

    public @Nullable Integer getStars() {
        return stars;
    }

    public @Nullable String getLicenseSpdx() {
        return licenseSpdx;
    }

    public @Nullable String getLicenseName() {
        return licenseName;
    }

    public List<String> getTopics() {
        return topics == null ? List.of() : List.copyOf(topics);
    }

    public @Nullable String getLanguage() {
        return language;
    }

    public @Nullable String getGithubDescription() {
        return githubDescription;
    }

    public @Nullable LocalDate getInfoDate() {
        return infoDate;
    }

    public int getInfoFailStreak() {
        return infoFailStreak;
    }

    public void updateInfo(RepoInfo info, LocalDate date) {
        this.stars = info.stars();
        this.licenseSpdx = info.licenseSpdx();
        this.licenseName = info.licenseName();
        this.topics = List.copyOf(info.topics());
        this.language = info.language();
        this.githubDescription = info.description();
        this.infoDate = date;
        this.infoFailStreak = 0;
    }

    public void markInfoMissing() {
        this.infoFailStreak++;
    }
}
