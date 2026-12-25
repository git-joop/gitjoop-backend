package com.gitjoop.core.repo;

import jakarta.persistence.*;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "repo_detail_document")
public class RepoDetailDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "snapshot_id")
    private RepoDetailSnapshot snapshot;

    @Column(name = "position", nullable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false)
    private RepoDocumentKind kind;

    @Column(name = "path", nullable = false)
    private String path;

    @Column(name = "content", nullable = false)
    private String content;

    protected RepoDetailDocument() {}

    public RepoDetailDocument(
            RepoDetailSnapshot snapshot, int position, RepoDocumentKind kind, String path, String content) {
        this.snapshot = snapshot;
        this.position = position;
        this.kind = kind;
        this.path = path;
        this.content = content;
    }

    public @Nullable Long getId() {
        return id;
    }

    public RepoDetailSnapshot getSnapshot() {
        return snapshot;
    }

    public int getPosition() {
        return position;
    }

    public RepoDocumentKind getKind() {
        return kind;
    }

    public String getPath() {
        return path;
    }

    public String getContent() {
        return content;
    }
}
