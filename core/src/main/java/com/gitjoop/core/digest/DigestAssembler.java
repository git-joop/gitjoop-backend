package com.gitjoop.core.digest;

import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.format.InlineMarks;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoLinkView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class DigestAssembler {

    private final String siteName;
    private final String baseUrl;

    public DigestAssembler(SiteView site) {
        this.siteName = site.name();
        this.baseUrl = site.baseUrl();
    }

    public DigestView assemble(
            LocalDate date, boolean preview, List<DigestRow> rows, @Nullable String trendingFirstFullName) {
        return digest(date, preview, rows, trendingFirstFullName, null);
    }

    public DigestView assemble(
            LocalDate date,
            boolean preview,
            List<DigestRow> rows,
            @Nullable String trendingFirstFullName,
            Map<Long, RepoPast> pasts) {
        return digest(date, preview, rows, trendingFirstFullName, pasts);
    }

    private DigestView digest(
            LocalDate date,
            boolean preview,
            List<DigestRow> rows,
            @Nullable String trendingFirstFullName,
            @Nullable Map<Long, RepoPast> pasts) {
        List<DigestRow> sorted =
                rows.stream().sorted(Comparator.comparingInt(DigestRow::rank)).toList();
        List<RepoCardView> newRepos = sorted.stream()
                .filter(DigestRow::newEntry)
                .map(row -> card(row, date, past(row, pasts)))
                .toList();
        List<StayLineView> stayRepos = sorted.stream()
                .filter(row -> !row.newEntry())
                .map(row -> stayLine(row, date, past(row, pasts)))
                .toList();
        DigestRow topNew =
                sorted.stream().filter(DigestRow::newEntry).findFirst().orElse(null);
        int newCount = newRepos.size();

        return new DigestView(
                date,
                DisplayText.dateLabel(date),
                DisplayText.shortDateLabel(date),
                preview,
                DisplayText.subject(siteName, date, newCount),
                topNew == null
                        ? preheader(sorted.size(), null, null, null, trendingFirstFullName)
                        : preheader(
                                sorted.size(),
                                topNew.volume(),
                                topNew.hook(),
                                topNew.fullName(),
                                trendingFirstFullName),
                newCount,
                DisplayText.countLabel(newCount),
                newRepos,
                stayRepos,
                newRepos.isEmpty() && !stayRepos.isEmpty() ? MoleFace.EMPTY_HANDED : null,
                baseUrl + "/archive/dates",
                pageUrl(date));
    }

    public static @Nullable String preheader(
            long introCount,
            @Nullable IntroVolume topNewVolume,
            @Nullable String topNewHook,
            @Nullable String topNewFullName,
            @Nullable String trendingFirstFullName) {
        if (introCount == 0) {
            return trendingFirstFullName == null ? null : DisplayText.preheader(null, trendingFirstFullName);
        }
        if (topNewVolume == null || topNewFullName == null) {
            return DisplayText.NO_NEW_PREHEADER;
        }
        CardKind kind = kindOf(topNewVolume);
        String hook = kind == CardKind.FULL || kind == CardKind.RETURN ? InlineMarks.strip(topNewHook) : null;
        return DisplayText.preheader(hook, topNewFullName);
    }

    private static CardKind kindOf(IntroVolume volume) {
        return switch (volume) {
            case FULL -> CardKind.FULL;
            case RETURN -> CardKind.RETURN;
            case LINE, SHORT -> CardKind.SHORT;
        };
    }

    private static @Nullable MoleFace cardFace(int rank) {
        return rank == 1 ? MoleFace.CHEERING : null;
    }

    public static MoleFace logFace(int rank, EntryKind entryKind) {
        if (rank == 1) {
            return MoleFace.CHEERING;
        }
        return entryKind == EntryKind.RETURNED ? MoleFace.RELIEVED : MoleFace.SURPRISED;
    }

    public static @Nullable String entryTag(EntryKind entryKind) {
        return entryKind == EntryKind.RETURNED ? DisplayText.ENTRY_TAG_RETURNED : null;
    }

    private static @Nullable RepoPast past(DigestRow row, @Nullable Map<Long, RepoPast> pasts) {
        return pasts == null ? null : pasts.getOrDefault(row.repoId(), RepoPast.NONE);
    }

    private @Nullable RepoLinkView repoLink(DigestRow row, LocalDate date, @Nullable RepoPast past) {
        if (past == null) {
            return null;
        }
        LocalDate fullDate = row.volume() == IntroVolume.FULL ? date : past.fullDate();
        if (fullDate == null && !row.newEntry() && !past.introduced()) {
            return null;
        }
        return RepoLinks.of(baseUrl, row.fullName(), DisplayText.anchorId(row.owner(), row.name()), fullDate);
    }

    public RepoCardView card(DigestRow row, LocalDate date) {
        return card(row, date, null);
    }

    private RepoCardView card(DigestRow row, LocalDate date, @Nullable RepoPast past) {
        CardKind kind = kindOf(row.volume());
        return card(row, date, kind, cardFace(row.rank()), entryTag(row.entryKind()), repoLink(row, date, past));
    }

    private StayLineView stayLine(DigestRow row, LocalDate date, @Nullable RepoPast past) {
        String anchorId = DisplayText.anchorId(row.owner(), row.name());
        return new StayLineView(
                row.fullName(),
                "https://github.com/" + row.fullName(),
                anchorId,
                pageUrl(date) + "#" + anchorId,
                repoLink(row, date, past),
                row.rank(),
                DisplayText.rankLabel(row.rank()),
                DisplayText.dayLabel(row.streakStartDate(), date),
                DisplayText.rankMove(row.previousRank(), row.rank()),
                DisplayText.releaseLabel(row.newReleaseTag()),
                past == null ? null : past.title());
    }

    private RepoCardView card(
            DigestRow row,
            LocalDate date,
            CardKind kind,
            @Nullable MoleFace face,
            @Nullable String entryTag,
            @Nullable RepoLinkView repoLink) {
        DisplayText.RankChange change = DisplayText.rankChange(row.previousRank(), row.rank());
        String anchorId = DisplayText.anchorId(row.owner(), row.name());
        boolean full = kind == CardKind.FULL;
        boolean introduced = full || kind == CardKind.RETURN;
        String reason = introduced ? InlineMarks.strip(row.reason()) : null;
        DetailView detailView = full ? DetailViews.read(row.detailDoc(), anchorId) : null;
        String returnNote = kind == CardKind.RETURN
                ? DisplayText.returnNote(row.lastIntroDate(), row.returnCount(), reason != null)
                : null;

        return new RepoCardView(
                kind,
                row.fullName(),
                "https://github.com/" + row.fullName(),
                anchorId,
                pageUrl(date) + "#" + anchorId,
                repoLink,
                row.rank(),
                DisplayText.rankLabel(row.rank()),
                change == null ? null : change.label(),
                change == null ? null : change.trend(),
                face,
                entryTag,
                row.todayStars() == null ? null : DisplayText.todayStars(row.todayStars()),
                row.totalStars() == null ? null : DisplayText.totalStars(row.totalStars()),
                DisplayText.ageLabel(row.githubCreatedAt(), date),
                introduced ? InlineMarks.strip(row.hook()) : null,
                introduced ? InlineMarks.strip(row.label()) : null,
                introduced ? InlineMarks.strip(row.oneLiner()) : null,
                returnNote,
                full ? InlineMarks.strip(row.easyExplanation()) : null,
                reason,
                reason == null ? null : blankToNull(row.evidenceText()),
                full && detailView == null ? blankToNull(row.detail()) : null,
                detailView);
    }

    private String pageUrl(LocalDate date) {
        return baseUrl + "/archive/" + date;
    }

    private static @Nullable String blankToNull(@Nullable String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
