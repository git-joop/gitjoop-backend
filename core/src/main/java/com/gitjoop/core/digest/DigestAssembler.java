package com.gitjoop.core.digest;

import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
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
        List<DigestRow> sorted =
                rows.stream().sorted(Comparator.comparingInt(DigestRow::rank)).toList();
        List<RepoCardView> newRepos = sorted.stream()
                .filter(DigestRow::newEntry)
                .map(row -> card(row, date))
                .toList();
        List<StayLineView> stayRepos = sorted.stream()
                .filter(row -> !row.newEntry())
                .map(row -> stayLine(row, date))
                .toList();
        List<RepoCardView> top10 = sorted.stream()
                .map(row -> row.newEntry() ? top10Card(card(row, date)) : stayCard(row, date))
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
                pageUrl(date),
                top10.size(),
                top10);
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
        String hook = kind == CardKind.FULL || kind == CardKind.RETURN ? blankToNull(topNewHook) : null;
        return DisplayText.preheader(hook, topNewFullName);
    }

    private static CardKind kindOf(IntroVolume volume) {
        return switch (volume) {
            case FULL -> CardKind.FULL;
            case RETURN -> CardKind.RETURN;
            case LINE, SHORT -> CardKind.SHORT;
        };
    }

    public static MoleFace face(int rank, EntryKind entryKind) {
        if (rank == 1) {
            return MoleFace.CHEERING;
        }
        return entryKind == EntryKind.RETURNED ? MoleFace.RELIEVED : MoleFace.SURPRISED;
    }

    public static @Nullable String entryTag(EntryKind entryKind) {
        return entryKind == EntryKind.RETURNED ? DisplayText.ENTRY_TAG_RETURNED : null;
    }

    public RepoCardView card(DigestRow row, LocalDate date) {
        CardKind kind = kindOf(row.volume());
        return card(row, date, kind, face(row.rank(), row.entryKind()), entryTag(row.entryKind()));
    }

    public static RepoCardView top10Card(RepoCardView card) {
        if (card.kind() != CardKind.RETURN) {
            return card;
        }
        return new RepoCardView(
                CardKind.FULL,
                card.fullName(),
                card.githubUrl(),
                card.anchorId(),
                card.detailUrl(),
                card.repoPageUrl(),
                card.rank(),
                card.rankLabel(),
                card.rankChange(),
                card.trend(),
                card.face(),
                card.entryTag(),
                card.todayStars(),
                card.totalStars(),
                card.ageLabel(),
                card.hook(),
                card.oneLiner(),
                card.returnNote(),
                card.easyExplanation(),
                card.reason(),
                card.evidenceText(),
                card.detail(),
                card.detailView());
    }

    private RepoCardView stayCard(DigestRow row, LocalDate date) {
        return card(row, date, CardKind.SHORT, null, null);
    }

    private StayLineView stayLine(DigestRow row, LocalDate date) {
        String anchorId = DisplayText.anchorId(row.owner(), row.name());
        return new StayLineView(
                row.fullName(),
                "https://github.com/" + row.fullName(),
                anchorId,
                pageUrl(date) + "#" + anchorId,
                row.rank(),
                DisplayText.rankLabel(row.rank()),
                DisplayText.dayLabel(row.streakStartDate(), date),
                DisplayText.rankMove(row.previousRank(), row.rank()),
                DisplayText.releaseLabel(row.newReleaseTag()));
    }

    private RepoCardView card(
            DigestRow row, LocalDate date, CardKind kind, @Nullable MoleFace face, @Nullable String entryTag) {
        DisplayText.RankChange change = DisplayText.rankChange(row.previousRank(), row.rank());
        String anchorId = DisplayText.anchorId(row.owner(), row.name());
        boolean full = kind == CardKind.FULL;
        boolean introduced = full || kind == CardKind.RETURN;
        String reason = introduced ? blankToNull(row.reason()) : null;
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
                "/repos/" + row.fullName(),
                row.rank(),
                DisplayText.rankLabel(row.rank()),
                change == null ? null : change.label(),
                change == null ? null : change.trend(),
                face,
                entryTag,
                row.todayStars() == null ? null : DisplayText.todayStars(row.todayStars()),
                row.totalStars() == null ? null : DisplayText.totalStars(row.totalStars()),
                DisplayText.ageLabel(row.githubCreatedAt(), date),
                introduced ? blankToNull(row.hook()) : null,
                introduced ? blankToNull(row.oneLiner()) : null,
                returnNote,
                full ? blankToNull(row.easyExplanation()) : null,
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
