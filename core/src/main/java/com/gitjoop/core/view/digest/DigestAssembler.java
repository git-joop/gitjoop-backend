package com.gitjoop.core.view.digest;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.format.DisplayText;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 하루치 소개 행 → {@link DigestView} (02-architecture.md §6.3, planning/02 §4.1). 메일과 웹이 같은 함수를 쓴다.
 *
 * <p>그날 소개 행을 <b>순위순으로 모두</b> {@code top10}에 늘어놓기만 한다. 순위·이력으로 섹션을 나누거나 행을 빼지
 * 않는다(선별은 {@code batch.select}의 규칙 한 곳, 02-architecture.md §2.6). 소개 행이 10개가 아닌 날에도 있는 행을
 * 모두 싣는다. 카드 종류는 최종 분량을 그대로 따른다(전체 소개 → FULL, 짧은 소개 → SHORT).
 */
@Component
public class DigestAssembler {

    private final String siteName;
    private final String baseUrl;

    public DigestAssembler(SiteView site) {
        this.siteName = site.name();
        this.baseUrl = site.baseUrl();
    }

    /** Trending 1위 이름을 따로 모를 때. 실린 레포 중 1위({@code rank == 1})가 있으면 그 레포를 1위로 본다. */
    public DigestView assemble(LocalDate date, boolean preview, List<DigestRow> rows) {
        return assemble(date, preview, rows, null);
    }

    /**
     * @param trendingFirstFullName 그날 Trending 1위 레포 이름(owner/name). 모르면 null.
     *     미리보기 문구는 Trending 1위가 hook과 함께 실렸으면 그 hook, 아니면 {@code 오늘의 1위: owner/name}이다
     *     (02-architecture.md §6.3). 1위가 실리지 않은 날(정상 흐름에서는 없음)에도 다른 레포의 hook을 쓰지 않는다.
     */
    public DigestView assemble(LocalDate date, boolean preview, List<DigestRow> rows, String trendingFirstFullName) {
        List<RepoCardView> top10 = rows.stream()
                .sorted(Comparator.comparingInt(DigestRow::rank))
                .map(row -> card(row, date, kindOf(row)))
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
                baseUrl + "/archive",
                pageUrl(date));
    }

    /**
     * 미리보기 문구(웹 아카이브 목록 W8의 headline과 같음). digest 조립과 아카이브 목록 집계(BE-026)가 같은 함수를 쓴다.
     * 1위 소개 행의 hook은 카드에 실리는 경우(전체 소개, 빈 값 아님)에만 쓴다.
     *
     * @param firstVolume   1위({@code rank == 1}) 소개 행의 최종 분량. 1위 소개 행이 없으면 null
     * @param firstHook     1위 소개 행의 hook
     * @param firstFullName 1위 소개 행 레포 이름(owner/name)
     * @param trendingFirstFullName 그날 Trending 1위 레포 이름. 모르면 null
     * @return 1위 소개 행도 Trending 1위 이름도 없으면 null
     */
    public static String preheader(IntroVolume firstVolume, String firstHook, String firstFullName,
                                   String trendingFirstFullName) {
        if (firstVolume != null) {
            String hook = kindOf(firstVolume) == CardKind.FULL ? blankToNull(firstHook) : null;
            return DisplayText.preheader(hook, firstFullName);
        }
        return trendingFirstFullName == null ? null : DisplayText.preheader(null, trendingFirstFullName);
    }

    /** 카드 종류 = 최종 분량. */
    static CardKind kindOf(DigestRow row) {
        return kindOf(row.volume());
    }

    private static CardKind kindOf(IntroVolume volume) {
        return switch (volume) {
            case FULL -> CardKind.FULL;
            case SHORT -> CardKind.SHORT;
        };
    }

    /** 카드 1장. 종류에 맞지 않는 필드는 null로 비운다 (05-tickets.md §3 주석). */
    public RepoCardView card(DigestRow row, LocalDate date, CardKind kind) {
        DisplayText.RankChange change = DisplayText.rankChange(row.previousRank(), row.rank());
        String anchorId = DisplayText.anchorId(row.owner(), row.name());
        boolean full = kind == CardKind.FULL;
        String reason = full ? blankToNull(row.reason()) : null;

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
                row.todayStars() == null ? null : DisplayText.todayStars(row.todayStars()),
                row.totalStars() == null ? null : DisplayText.totalStars(row.totalStars()),
                DisplayText.ageLabel(row.githubCreatedAt(), date),
                full ? blankToNull(row.hook()) : null,
                full ? blankToNull(row.oneLiner()) : null,
                full ? blankToNull(row.easyExplanation()) : null,
                reason,
                reason == null ? null : blankToNull(row.evidenceText()),
                full ? blankToNull(row.detail()) : null);
    }

    private String pageUrl(LocalDate date) {
        return baseUrl + "/archive/" + date;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
