package com.gitjoop.core.view.digest;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.repo.ReleaseDate;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.view.format.DisplayText;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    private final ReleaseRepository releases;

    public DigestLoader(EntityManager em, ReleaseRepository releases) {
        this.em = em;
        this.releases = releases;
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
        if (onlyRepo != null) {
            introQuery.setParameter("repo", onlyRepo);
            entryQuery.setParameter("repo", onlyRepo);
        }
        List<Introduction> intros = introQuery.getResultList();
        if (intros.isEmpty()) {
            return List.of();
        }
        Map<Long, TrendingEntry> entries = entryQuery.getResultList().stream()
                .collect(Collectors.toMap(e -> e.getRepo().getId(), e -> e, (a, b) -> a));
        Map<Long, Map<String, LocalDate>> releaseDates = releaseDates(intros);

        return intros.stream()
                .map(i -> toRow(i, entries.get(i.getRepo().getId()),
                        releaseDates.getOrDefault(i.getRepo().getId(), Map.of())))
                .toList();
    }

    /**
     * 근거 문구를 새로 만들어야 하는 소개 행(저장된 문구 없음)의 릴리스 근거 태그만 골라, 그 릴리스의 발행일을 레포별로 읽는다.
     * 프로젝션이라 릴리스 본문은 읽지 않는다(BE-026). 필요한 태그가 없으면 조회하지 않는다.
     */
    private Map<Long, Map<String, LocalDate>> releaseDates(List<Introduction> intros) {
        Set<Long> repoIds = new HashSet<>();
        Set<String> tags = new HashSet<>();
        for (Introduction i : intros) {
            if (hasStoredEvidenceText(i)) {
                continue;
            }
            List<String> needed = DisplayText.releaseTags(i.getEvidenceIds());
            if (!needed.isEmpty()) {
                repoIds.add(i.getRepo().getId());
                tags.addAll(needed);
            }
        }
        if (tags.isEmpty()) {
            return Map.of();
        }
        Map<Long, Map<String, LocalDate>> byRepo = new HashMap<>();
        for (ReleaseDate r : releases.findReleaseDates(repoIds, tags)) {
            byRepo.computeIfAbsent(r.repoId(), k -> new HashMap<>())
                    .put(r.tag(), r.publishedAt().atZone(CoreConfiguration.ZONE).toLocalDate());
        }
        return byRepo;
    }

    private static boolean hasStoredEvidenceText(Introduction i) {
        return i.getEvidenceText() != null && !i.getEvidenceText().isBlank();
    }

    private static DigestRow toRow(Introduction i, TrendingEntry entry, Map<String, LocalDate> releaseDates) {
        Repo repo = i.getRepo();
        IntroVolume volume = i.getFinalVolume() != null ? i.getFinalVolume() : i.getVolume();
        return new DigestRow(
                repo.getOwner(),
                repo.getName(),
                i.getRank(),
                i.getPreviousRank(),
                volume,
                i.getHook(),
                i.getOneLiner(),
                i.getEasyExplanation(),
                i.getReason(),
                evidenceText(i, releaseDates),
                i.getDetail(),
                entry == null ? null : entry.getTodayStars(),
                entry == null ? null : entry.getTotalStars(),
                repo.getGithubCreatedAt());
    }

    /** 저장된 근거 문구가 있으면 그대로, 없으면 evidenceIds를 바꿔 만든다. */
    private static String evidenceText(Introduction i, Map<String, LocalDate> releaseDates) {
        if (hasStoredEvidenceText(i)) {
            return i.getEvidenceText();
        }
        if (i.getEvidenceIds() == null) {
            return null;
        }
        return DisplayText.evidenceText(i.getEvidenceIds(), releaseDates);
    }
}
