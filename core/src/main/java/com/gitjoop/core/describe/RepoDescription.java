package com.gitjoop.core.describe;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "repo_description")
public class RepoDescription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "repo_id", nullable = false)
    private long repoId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false)
    private DescriptionKind kind;

    @Column(name = "description_date", nullable = false)
    private LocalDate descriptionDate;

    @Column(name = "summary", nullable = false)
    private String summary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "features", nullable = false)
    private List<String> features;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false)
    private DescriptionCategory category;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "what", nullable = false)
    private List<String> what;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "how", nullable = false)
    private DescriptionHow how;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "who", nullable = false)
    private List<String> who;

    @Column(name = "change_note")
    private @Nullable String changeNote;

    @Column(name = "source_snapshot_id", nullable = false)
    private long sourceSnapshotId;

    @Column(name = "is_current", nullable = false)
    private boolean current;

    @Column(name = "no_impact_readme_hash")
    private @Nullable String noImpactReadmeHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RepoDescription() {}

    public RepoDescription(
            long repoId,
            DescriptionKind kind,
            LocalDate descriptionDate,
            RepoDescriptionContent content,
            long sourceSnapshotId,
            Instant now) {
        this.repoId = repoId;
        this.kind = kind;
        this.descriptionDate = descriptionDate;
        this.summary = content.summary();
        this.features = content.features();
        this.category = content.category();
        this.what = content.what();
        this.how = content.how();
        this.who = content.who();
        this.changeNote = content.changeNote();
        this.sourceSnapshotId = sourceSnapshotId;
        this.current = true;
        this.createdAt = now;
    }

    public @Nullable Long getId() {
        return id;
    }

    public long getRepoId() {
        return repoId;
    }

    public DescriptionKind getKind() {
        return kind;
    }

    public LocalDate getDescriptionDate() {
        return descriptionDate;
    }

    public RepoDescriptionContent content() {
        return new RepoDescriptionContent(summary, features, category, what, how, who, changeNote);
    }

    public String getSummary() {
        return summary;
    }

    public List<String> getFeatures() {
        return features;
    }

    public DescriptionCategory getCategory() {
        return category;
    }

    public List<String> getWhat() {
        return what;
    }

    public DescriptionHow getHow() {
        return how;
    }

    public List<String> getWho() {
        return who;
    }

    public @Nullable String getChangeNote() {
        return changeNote;
    }

    public long getSourceSnapshotId() {
        return sourceSnapshotId;
    }

    public boolean isCurrent() {
        return current;
    }

    public void retire() {
        this.current = false;
    }

    public @Nullable String getNoImpactReadmeHash() {
        return noImpactReadmeHash;
    }

    public void markNoImpact(String readmeHash) {
        this.noImpactReadmeHash = readmeHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
