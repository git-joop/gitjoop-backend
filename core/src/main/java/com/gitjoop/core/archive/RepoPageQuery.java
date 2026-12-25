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
import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.repoimage.RepoImageQuery;
import com.gitjoop.core.view.DescriptionChangeView;
import com.gitjoop.core.view.IntroArticleView;
import com.gitjoop.core.view.IntroDayView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.ParagraphView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoDescriptionView;
import com.gitjoop.core.view.RepoImageView;
import com.gitjoop.core.view.RepoInfoView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SimilarRepoView;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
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
    public Optional<RepoPageView> repoPage(String owner, String name, @Nullable LocalDate date) {
        Optional<Repo> found = repos.findBestByFullNameIgnoreCase(owner + "/" + name);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Repo repo = found.get();
        List<Introduction> intros = introductions.findPublicNewEntriesByRepo(repo);
        if (intros.isEmpty()) {
            return Optional.empty();
        }
        long repoId = Objects.requireNonNull(repo.getId());
        String anchorId = DisplayText.anchorId(repo.getOwner(), repo.getName());

        List<RepoDescription> versions = descriptions.findByRepoIdOrderByIdDesc(repoId);
        RepoDescription current =
                versions.stream().filter(RepoDescription::isCurrent).findFirst().orElse(null);
        LastEntry lastEntry = pages.findLastPublicEntry(repoId).orElse(null);
        List<Introduction> fulls = intros.stream()
                .filter(i -> i.effectiveVolume() == IntroVolume.FULL)
                .toList();
        Introduction latestFull = fulls.isEmpty() ? null : fulls.getFirst();
        Introduction shown = fulls.stream()
                .filter(i -> i.getRun().getRunDate().equals(date))
                .findFirst()
                .orElse(latestFull);

        String language = blankToNull(repo.getLanguage());
        if (language == null && lastEntry != null) {
            language = blankToNull(lastEntry.getLanguage());
        }
        String summary = current == null ? null : InlineMarks.strip(current.getSummary());
        if (summary == null && latestFull != null) {
            summary = InlineMarks.strip(latestFull.getOneLiner());
        }
        String hook = shown == null ? null : InlineMarks.strip(shown.getHook());
        IntroArticleView article = shown == null ? null : article(shown, repo, anchorId, date);

        return Optional.of(new RepoPageView(
                repo.getFullName(),
                repo.getOwner(),
                repo.getName(),
                "https://github.com/" + repo.getFullName(),
                images.visible(repoId)
                        .map(i -> new RepoImageView(i.url(), i.width(), i.height(), repo.getFullName() + " 레포 이미지"))
                        .orElse(null),
                hook == null ? summary : hook,
                summary,
                language,
                LanguageTone.of(language),
                current == null ? null : DisplayText.categoryLabel(current.getCategory()),
                repo.getTopics(),
                current == null ? null : description(current),
                info(repo, lastEntry, language, intros.getLast(), current),
                current == null ? List.of() : changes(versions),
                article,
                shown == null ? List.of() : introDays(fulls, shown.getRun().getRunDate(), repo),
                intros.stream().map(i -> log(i, repo, anchorId)).toList(),
                similar(repoId, current, repo.getTopics(), language)));
    }

    private static RepoDescriptionView description(RepoDescription d) {
        return new RepoDescriptionView(
                d.getFeatures().stream()
                        .map(InlineMarks::strip)
                        .filter(Objects::nonNull)
                        .toList(),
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
                language,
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
        String note = InlineMarks.strip(version.getChangeNote());
        return note == null ? REWRITTEN : note;
    }

    private @Nullable IntroArticleView article(
            Introduction intro, Repo repo, String anchorId, @Nullable LocalDate requested) {
        DigestRow row = loader.load(intro.getRun(), repo).stream().findFirst().orElse(null);
        if (row == null) {
            return null;
        }
        LocalDate date = intro.getRun().getRunDate();
        String day = DisplayText.monthDayLabel(date);
        RepoCardView card = assembler.card(row, date);
        return new IntroArticleView(
                card,
                DetailViews.easyParagraphs(card),
                day + " 소개",
                day + "에 쓴 글이에요.",
                dayUrl(date, anchorId),
                date.equals(requested));
    }

    private static List<IntroDayView> introDays(List<Introduction> fulls, LocalDate shown, Repo repo) {
        if (fulls.size() < 2) {
            return List.of();
        }
        return fulls.stream()
                .map(i -> new IntroDayView(
                        DisplayText.fullDateLabel(i.getRun().getRunDate()),
                        introUrl(repo, i.getRun().getRunDate()),
                        i.getRun().getRunDate().equals(shown)))
                .toList();
    }

    private static IntroLogView log(Introduction intro, Repo repo, String anchorId) {
        LocalDate date = intro.getRun().getRunDate();
        IntroVolume volume = intro.effectiveVolume();
        boolean shortOnly = volume == IntroVolume.SHORT;
        return new IntroLogView(
                DisplayText.fullDateLabel(date),
                DisplayText.rankLabel(intro.getRank()),
                DigestAssembler.logFace(intro.getRank(), intro.getEntryKind()),
                shortOnly ? null : logLine(intro, volume),
                shortOnly,
                dayUrl(date, anchorId),
                volume == IntroVolume.FULL ? introUrl(repo, date) : null);
    }

    private static @Nullable String logLine(Introduction intro, IntroVolume volume) {
        String reason = InlineMarks.strip(intro.getReason());
        if (volume == IntroVolume.RETURN) {
            return DisplayText.returnNote(intro.getLastIntroDate(), intro.getReturnCount(), reason != null);
        }
        return reason == null ? InlineMarks.strip(intro.getHook()) : reason;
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

    private static String introUrl(Repo repo, LocalDate date) {
        return "/repos/" + repo.getFullName() + "?date=" + date;
    }

    private static String dayUrl(LocalDate date, String anchorId) {
        return "/archive/" + date + "#" + anchorId;
    }

    private static @Nullable String blankToNull(@Nullable String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
