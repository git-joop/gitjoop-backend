package com.gitjoop.core.repo;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * GitHub 정식 릴리스. (repo_id, tag) 유일. 새 릴리스 = 직전 상세 수집 이후 발행.
 */
@Entity
@Table(name = "release")
public class Release {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repo_id")
    private Repo repo;

    @Column(name = "tag", nullable = false)
    private String tag;

    @Column(name = "name")
    private String name;

    @Column(name = "body")
    private String body;

    @Column(name = "html_url")
    private String htmlUrl;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Release() {
    }

    public Release(Repo repo, String tag, String name, String body, String htmlUrl, Instant publishedAt, Instant now) {
        this.repo = repo;
        this.tag = tag;
        this.name = name;
        this.body = body;
        this.htmlUrl = htmlUrl;
        this.publishedAt = publishedAt;
        this.createdAt = now;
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

    public String getTag() {
        return tag;
    }

    public void setTag(String tag) {
        this.tag = tag;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public String getHtmlUrl() {
        return htmlUrl;
    }

    public void setHtmlUrl(String htmlUrl) {
        this.htmlUrl = htmlUrl;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

}
