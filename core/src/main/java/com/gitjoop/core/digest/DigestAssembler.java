package com.gitjoop.core.digest;

import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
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
        boolean firstDay = sorted.stream().allMatch(row -> row.previousRank() == null);
        List<RepoCardView> top10 = sorted.stream()
                .map(row -> card(row, date, kindOf(row), face(row.rank(), row.previousRank() != null, firstDay)))
                .toList();
        DigestRow first = rows.stream()
                .sorted(Comparator.comparingInt(DigestRow::rank))
                .filter(r -> r.rank() == 1)
                .findFirst()
                .orElse(null);
        int total = top10.size();

        return new DigestView(
                date,
                DisplayText.dateLabel(date),
                DisplayText.shortDateLabel(date),
                preview,
                DisplayText.subject(siteName, date, total),
                first == null
                        ? preheader(null, null, null, trendingFirstFullName)
                        : preheader(first.volume(), first.hook(), first.fullName(), trendingFirstFullName),
                total,
                top10,
                baseUrl + "/archive/dates",
                pageUrl(date));
    }

    public static @Nullable String preheader(
            @Nullable IntroVolume firstVolume,
            @Nullable String firstHook,
            @Nullable String firstFullName,
            @Nullable String trendingFirstFullName) {
        if (firstVolume != null) {
            String hook = kindOf(firstVolume) == CardKind.FULL ? blankToNull(firstHook) : null;
            return DisplayText.preheader(hook, firstFullName);
        }
        return trendingFirstFullName == null ? null : DisplayText.preheader(null, trendingFirstFullName);
    }

    static CardKind kindOf(DigestRow row) {
        return kindOf(row.volume());
    }

    private static CardKind kindOf(IntroVolume volume) {
        return switch (volume) {
            case FULL, RETURN -> CardKind.FULL;
            case LINE, SHORT -> CardKind.SHORT;
        };
    }

    public static MoleFace face(int rank, boolean hasPreviousRank, boolean firstDay) {
        if (rank == 1) {
            return MoleFace.HAPPY;
        }
        return hasPreviousRank || firstDay ? MoleFace.BASIC : MoleFace.SURPRISED;
    }

    public RepoCardView card(DigestRow row, LocalDate date, CardKind kind) {
        return card(row, date, kind, MoleFace.BASIC);
    }

    private RepoCardView card(DigestRow row, LocalDate date, CardKind kind, MoleFace face) {
        DisplayText.RankChange change = DisplayText.rankChange(row.previousRank(), row.rank());
        String anchorId = DisplayText.anchorId(row.owner(), row.name());
        boolean full = kind == CardKind.FULL;
        String reason = full ? blankToNull(row.reason()) : null;
        DetailView detailView = full ? DetailViews.read(row.detailDoc(), anchorId) : null;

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
                row.todayStars() == null ? null : DisplayText.todayStars(row.todayStars()),
                row.totalStars() == null ? null : DisplayText.totalStars(row.totalStars()),
                DisplayText.ageLabel(row.githubCreatedAt(), date),
                full ? blankToNull(row.hook()) : null,
                full ? blankToNull(row.oneLiner()) : null,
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
