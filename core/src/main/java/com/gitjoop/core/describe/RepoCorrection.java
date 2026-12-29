package com.gitjoop.core.describe;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "repo_correction")
public class RepoCorrection {

    @Id
    @Column(name = "repo_id")
    private Long repoId;

    @Enumerated(EnumType.STRING)
    @Column(name = "category")
    private @Nullable DescriptionCategory category;

    @Column(name = "category_date")
    private @Nullable LocalDate categoryDate;

    @Column(name = "summary")
    private @Nullable String summary;

    @Column(name = "summary_date")
    private @Nullable LocalDate summaryDate;

    protected RepoCorrection() {}

    public long getRepoId() {
        return repoId;
    }

    public @Nullable DescriptionCategory getCategory() {
        return category;
    }

    public @Nullable LocalDate getCategoryDate() {
        return categoryDate;
    }

    public @Nullable String getSummary() {
        return summary;
    }

    public @Nullable LocalDate getSummaryDate() {
        return summaryDate;
    }
}
