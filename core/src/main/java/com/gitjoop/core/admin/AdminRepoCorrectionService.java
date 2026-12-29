package com.gitjoop.core.admin;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.RepoCorrection;
import com.gitjoop.core.describe.RepoCorrectionRepository;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminRepoCorrectionService {

    static final int SUMMARY_MAX_CHARS = 200;

    private static final Pattern LINE_BREAKS = Pattern.compile("\\R+");

    private final RepoRepository repos;
    private final RepoDescriptionRepository descriptions;
    private final RepoCorrectionRepository corrections;
    private final Clock clock;

    public AdminRepoCorrectionService(
            RepoRepository repos,
            RepoDescriptionRepository descriptions,
            RepoCorrectionRepository corrections,
            Clock clock) {
        this.repos = repos;
        this.descriptions = descriptions;
        this.corrections = corrections;
        this.clock = clock;
    }

    private record Corrected<T>(T value, LocalDate date) {}

    @Transactional
    public CorrectionResult save(String fullName, DescriptionCategory category, String typedSummary) {
        RepoDescription ai = current(fullName).orElse(null);
        if (ai == null) {
            return CorrectionResult.NO_DESCRIPTION;
        }
        long repoId = ai.getRepoId();
        RepoCorrection old = corrections.findById(repoId).orElse(null);
        String summary = tidy(typedSummary);
        Corrected<DescriptionCategory> newCategory = corrected(
                category,
                ai.getCategory(),
                old == null ? null : old.getCategory(),
                old == null ? null : old.getCategoryDate());
        Corrected<String> newSummary = corrected(
                summary,
                tidy(ai.getSummary()),
                old == null ? null : old.getSummary(),
                old == null ? null : old.getSummaryDate());
        if (newSummary != null && summary.isEmpty()) {
            return CorrectionResult.SUMMARY_BLANK;
        }
        if (newSummary != null && summary.length() > SUMMARY_MAX_CHARS) {
            return CorrectionResult.SUMMARY_TOO_LONG;
        }
        if (newCategory == null && newSummary == null) {
            corrections.clear(repoId);
        } else {
            corrections.put(
                    repoId,
                    newCategory == null ? null : newCategory.value().name(),
                    newCategory == null ? null : newCategory.date(),
                    newSummary == null ? null : newSummary.value(),
                    newSummary == null ? null : newSummary.date());
        }
        return CorrectionResult.SAVED;
    }

    @Transactional
    public boolean reset(String fullName) {
        Optional<RepoDescription> ai = current(fullName);
        ai.ifPresent(description -> corrections.clear(description.getRepoId()));
        return ai.isPresent();
    }

    private Optional<RepoDescription> current(String fullName) {
        return repos.findBestByFullNameIgnoreCase(fullName)
                .map(Repo::getId)
                .flatMap(repoId -> descriptions.findCurrent(Objects.requireNonNull(repoId)));
    }

    private <T> @Nullable Corrected<T> corrected(
            T typed, T aiValue, @Nullable T oldValue, @Nullable LocalDate oldDate) {
        if (typed.equals(aiValue)) {
            return null;
        }
        return typed.equals(oldValue) && oldDate != null
                ? new Corrected<>(typed, oldDate)
                : new Corrected<>(typed, LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE));
    }

    private static String tidy(String text) {
        return LINE_BREAKS.matcher(text.replace("\0", "")).replaceAll(" ").strip();
    }
}
