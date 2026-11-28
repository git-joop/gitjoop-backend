package com.gitjoop.core.repo;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 깃줍이 본 적 있는 레포. full_name(owner/name)으로 구분한다.
 */
@Entity
@Table(name = "repository")
public class Repo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "owner", nullable = false)
    private String owner;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "first_seen_date", nullable = false)
    private LocalDate firstSeenDate;

    @Column(name = "github_created_at")
    private Instant githubCreatedAt;

    @Column(name = "last_full_intro_date")
    private LocalDate lastFullIntroDate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Repo() {
    }

    public Repo(String owner, String name, LocalDate firstSeenDate, Instant now) {
        this.owner = owner;
        this.name = name;
        this.firstSeenDate = firstSeenDate;
        this.fullName = owner + "/" + name;
        this.createdAt = now;
    }

    public Long getId() {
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

    public Instant getGithubCreatedAt() {
        return githubCreatedAt;
    }

    public void setGithubCreatedAt(Instant githubCreatedAt) {
        this.githubCreatedAt = githubCreatedAt;
    }

    public LocalDate getLastFullIntroDate() {
        return lastFullIntroDate;
    }

    public void setLastFullIntroDate(LocalDate lastFullIntroDate) {
        this.lastFullIntroDate = lastFullIntroDate;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

}
