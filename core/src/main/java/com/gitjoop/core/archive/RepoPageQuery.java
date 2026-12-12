package com.gitjoop.core.archive;

import com.gitjoop.core.archive.RepoPageRepository.LastEntry;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.digest.DetailViews;
import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.digest.DigestLoader;
import com.gitjoop.core.digest.DigestRow;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.format.InlineMarks;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.repoimage.RepoImageQuery;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DescriptionChangeView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.LatestDetailView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.ParagraphView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoDescriptionView;
import com.gitjoop.core.view.RepoImageView;
import com.gitjoop.core.view.RepoInfoView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SimilarRepoView;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RepoPageQuery {

    static final String FIRST_WRITTEN = "깃줍이 이 레포 설명을 처음 썼어요.";
    static final String REWRITTEN = "설명을 다시 썼어요";

    private final RepoRepository repos;
    private final IntroductionRepository introductions;
    private final RepoDescriptionRepository descriptions;
    private final RepoImageQuery images;
    private final RepoPageRepository pages;
    private final DigestLoader loader;
    private final DigestAssembler assembler;

    public RepoPageQuery(
            RepoRepository repos,
            IntroductionRepository introductions,
            RepoDescriptionRepository descriptions,
            RepoImageQuery images,
            RepoPageRepository pages,
            DigestLoader loader,
            DigestAssembler assembler) {
        this.repos = repos;
        this.introductions = introductions;
        this.descriptions = descriptions;
        this.images = images;
        this.pages = pages;
        this.loader = loader;
        this.assembler = assembler;
    }

    @Transactional(readOnly = true)
    public Optional<RepoPageView> repoPage(String owner, String name) {
        Optional<Repo> found = repos.findBestByFullNameIgnoreCase(owner + "/" + name);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Repo repo = found.get();
        List<Introduction> intros = introductions.findPublicByRepo(repo);
        if (intros.isEmpty()) {
            return Optional.empty();
        }
        long repoId = Objects.requireNonNull(repo.getId());
        String anchorId = DisplayText.anchorId(repo.getOwner(), repo.getName());

        List<RepoDescription> versions = descriptions.findByRepoIdOrderByIdDesc(repoId);
        RepoDescription current =
                versions.stream().filter(RepoDescription::isCurrent).findFirst().orElse(null);
        LastEntry lastEntry = pages.findLastPublicEntry(repoId).orElse(null);
        Set<Long> runsWithPreviousRank = new HashSet<>(pages.findPublicRunIdsWithPreviousRank(repoId));
        Introduction latestFull = intros.stream()
                .filter(i -> i.effectiveVolume() == IntroVolume.FULL)
                .findFirst()
                .orElse(null);

        String language = blankToNull(repo.getLanguage());
        if (language == null && lastEntry != null) {
            language = blankToNull(lastEntry.getLanguage());
        }
        String summary = current != null
                ? current.getSummary()
                : latestFull == null ? null : blankToNull(latestFull.getOneLiner());

        return Optional.of(new RepoPageView(
                repo.getFullName(),
                repo.getOwner(),
                repo.getName(),
                "https://github.com/" + repo.getFullName(),
                DisplayText.tile(repo.getOwner()),
                images.visible(repoId)
                        .map(i -> new RepoImageView(i.url(), i.width(), i.height(), repo.getFullName() + " 레포 이미지"))
                        .orElse(null),
                summary,
                language,
                current == null ? null : DisplayText.categoryLabel(current.getCategory()),
                repo.getTopics(),
                current == null ? null : description(current),
                info(repo, lastEntry, language, intros.getLast(), current),
                current == null ? List.of() : changes(versions),
                latestFull == null ? null : latestDetail(latestFull, repo, anchorId),
                intros.stream().map(i -> log(i, anchorId, runsWithPreviousRank)).toList(),
                similar(repoId, current, repo.getTopics(), language)));
    }

    private static RepoDescriptionView description(RepoDescription d) {
        return new RepoDescriptionView(
                d.getFeatures(),
                paragraphs(d.getWhat()),
                paragraphs(d.getHow().paragraphs()),
                DetailViews.flow(d.getHow().flow()),
                paragraphs(d.getWho()));
    }

    private static List<ParagraphView> paragraphs(List<String> texts) {
        return texts.stream().map(t -> new ParagraphView(InlineMarks.parse(t))).toList();
    }

    private static RepoInfoView info(
            Repo repo,
            @Nullable LastEntry lastEntry,
            @Nullable String language,
            Introduction first,
            @Nullable RepoDescription current) {
        Integer stars = repo.getStars();
        LocalDate asOf = repo.getInfoDate();
        if (stars == null || asOf == null) {
            stars = lastEntry == null ? null : lastEntry.getTotalStars();
            asOf = lastEntry == null ? null : lastEntry.getRunDate();
        }
        return new RepoInfoView(
                stars == null ? null : DisplayText.starCount(stars),
                asOf == null ? null : DisplayText.asOfLabel(asOf),
                DisplayText.orNone(language),
                DisplayText.licenseLabel(repo.getLicenseSpdx()),
                DisplayText.fullDateLabel(first.getRun().getRunDate()),
                current == null ? null : DisplayText.fullDateLabel(current.getDescriptionDate()));
    }

    private static List<DescriptionChangeView> changes(List<RepoDescription> versions) {
        return versions.stream()
                .map(v -> new DescriptionChangeView(DisplayText.fullDateLabel(v.getDescriptionDate()), changeText(v)))
                .toList();
    }

    private static String changeText(RepoDescription version) {
        if (version.getKind() == DescriptionKind.NEW) {
            return FIRST_WRITTEN;
        }
        String note = blankToNull(version.getChangeNote());
        return note == null ? REWRITTEN : note;
    }

    private @Nullable LatestDetailView latestDetail(Introduction intro, Repo repo, String anchorId) {
        DigestRow row = loader.load(intro.getRun(), repo).stream().findFirst().orElse(null);
        if (row == null) {
            return null;
        }
        LocalDate date = intro.getRun().getRunDate();
        RepoCardView card = assembler.card(row, date, CardKind.FULL);
        if (!card.hasDetail()) {
            return null;
        }
        return new LatestDetailView(
                DisplayText.fullDateLabel(date) + " " + DisplayText.rankLabel(intro.getRank()) + "로 소개",
                dayUrl(date, anchorId),
                DisplayText.monthDayLabel(date) + " 소개 전체 보기 →",
                card);
    }

    private static IntroLogView log(Introduction intro, String anchorId, Set<Long> runsWithPreviousRank) {
        LocalDate date = intro.getRun().getRunDate();
        boolean shortOnly = intro.effectiveVolume() == IntroVolume.SHORT;
        String line = null;
        if (!shortOnly) {
            line = blankToNull(intro.getReason());
            if (line == null) {
                line = blankToNull(intro.getHook());
            }
        }
        return new IntroLogView(
                DisplayText.fullDateLabel(date),
                DisplayText.rankLabel(intro.getRank()),
                face(intro, runsWithPreviousRank),
                line,
                shortOnly,
                dayUrl(date, anchorId));
    }

    private static MoleFace face(Introduction intro, Set<Long> runsWithPreviousRank) {
        boolean firstDay = !runsWithPreviousRank.contains(intro.getRun().getId());
        return DigestAssembler.face(intro.getRank(), intro.getPreviousRank() != null, firstDay);
    }

    private List<SimilarRepoView> similar(
            long repoId, @Nullable RepoDescription current, List<String> topics, @Nullable String language) {
        return pages
                .findSimilar(
                        repoId,
                        current == null ? "" : current.getCategory().name(),
                        topics.toArray(String[]::new),
                        language == null ? "" : language)
                .stream()
                .map(s -> new SimilarRepoView(
                        s.getFullName(), "/repos/" + s.getOwner() + "/" + s.getName(), DisplayText.tile(s.getOwner())))
                .toList();
    }

    private static String dayUrl(LocalDate date, String anchorId) {
        return "/archive/" + date + "#" + anchorId;
    }

    private static @Nullable String blankToNull(@Nullable String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
