package com.gitjoop.core.view.digest;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.view.format.DisplayText;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 하루치 소개 행(introduction)과 그날 Trending 값·릴리스를 읽어 {@link DigestRow}로 바꾼다.
 * 공개 여부는 따지지 않는다(호출하는 쪽이 정함).
 */
@Component
@Transactional(readOnly = true)
public class DigestLoader {

    private final EntityManager em;

    public DigestLoader(EntityManager em) {
        this.em = em;
    }

    /** 그날 소개 행 전부, 순위순. */
    public List<DigestRow> load(DailyRun run) {
        return load(run, null);
    }

    /** 그날 소개 행 중 {@code onlyRepo}의 것만 (null이면 전부), 순위순. */
    public List<DigestRow> load(DailyRun run, Repo onlyRepo) {
        String repoFilter = onlyRepo == null ? "" : " and i.repo = :repo";
        var introQuery = em.createQuery(
                "select i from Introduction i join fetch i.repo where i.run = :run" + repoFilter
                        + " order by i.rank", Introduction.class)
                .setParameter("run", run);
        var entryQuery = em.createQuery(
                "select e from TrendingEntry e where e.snapshot.run = :run" + repoFilter.replace("i.", "e."),
                TrendingEntry.class)
                .setParameter("run", run);
        var detailQuery = em.createQuery(
                "select d from RepoDetailSnapshot d where d.run = :run" + repoFilter.replace("i.", "d."),
                RepoDetailSnapshot.class)
                .setParameter("run", run);
        if (onlyRepo != null) {
            introQuery.setParameter("repo", onlyRepo);
            entryQuery.setParameter("repo", onlyRepo);
            detailQuery.setParameter("repo", onlyRepo);
        }
        List<Introduction> intros = introQuery.getResultList();
        if (intros.isEmpty()) {
            return List.of();
        }
        Map<Long, TrendingEntry> entries = entryQuery.getResultList().stream()
                .collect(Collectors.toMap(e -> e.getRepo().getId(), e -> e, (a, b) -> a));
        Map<Long, String> latestTags = new HashMap<>();
        for (RepoDetailSnapshot d : detailQuery.getResultList()) {
            if (d.getLatestReleaseTag() != null) {
                latestTags.put(d.getRepo().getId(), d.getLatestReleaseTag());
            }
        }
        Map<Long, List<Release>> releases = em.createQuery(
                        "select r from Release r where r.repo in :repos", Release.class)
                .setParameter("repos", intros.stream().map(Introduction::getRepo).toList())
                .getResultList().stream()
                .collect(Collectors.groupingBy(r -> r.getRepo().getId()));

        Instant runEnd = run.getRunDate().plusDays(1).atStartOfDay(CoreConfiguration.ZONE).toInstant();
        return intros.stream()
                .map(i -> toRow(i, entries.get(i.getRepo().getId()),
                        latestTags.get(i.getRepo().getId()),
                        releases.getOrDefault(i.getRepo().getId(), List.of()), runEnd))
                .toList();
    }

    private static DigestRow toRow(Introduction i, TrendingEntry entry, String detailTag,
                                   List<Release> releases, Instant runEnd) {
        Repo repo = i.getRepo();
        IntroVolume volume = i.getFinalVolume() != null ? i.getFinalVolume() : i.getVolume();
        String releaseTag = volume == IntroVolume.CHANGE ? releaseTag(detailTag, releases, runEnd) : null;
        return new DigestRow(
                repo.getOwner(),
                repo.getName(),
                i.getRank(),
                i.getPreviousRank(),
                i.isTop10(),
                i.isNewEntry(),
                i.isReentry(),
                i.getTop10StreakDays(),
                volume,
                i.getHook(),
                i.getOneLiner(),
                i.getEasyExplanation(),
                i.getReason(),
                evidenceText(i, releases),
                i.getDetail(),
                i.getChangeSummary(),
                entry == null ? null : entry.getTodayStars(),
                entry == null ? null : entry.getTotalStars(),
                repo.getGithubCreatedAt(),
                releaseTag);
    }

    /** 그날 상세 수집의 최신 릴리스 태그, 없으면 그날까지 발행된 가장 최근 릴리스. */
    private static String releaseTag(String detailTag, List<Release> releases, Instant runEnd) {
        if (detailTag != null) {
            return detailTag;
        }
        return releases.stream()
                .filter(r -> r.getPublishedAt().isBefore(runEnd))
                .max(Comparator.comparing(Release::getPublishedAt))
                .map(Release::getTag)
                .orElse(null);
    }

    /** 저장된 근거 문구가 있으면 그대로, 없으면 evidenceIds를 바꿔 만든다. */
    private static String evidenceText(Introduction i, List<Release> releases) {
        if (i.getEvidenceText() != null && !i.getEvidenceText().isBlank()) {
            return i.getEvidenceText();
        }
        if (i.getEvidenceIds() == null) {
            return null;
        }
        Map<String, LocalDate> dates = new HashMap<>();
        for (Release r : releases) {
            dates.put(r.getTag(), r.getPublishedAt().atZone(CoreConfiguration.ZONE).toLocalDate());
        }
        return DisplayText.evidenceText(i.getEvidenceIds(), dates);
    }
}
