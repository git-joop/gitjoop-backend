package com.gitjoop.core.view.digest;

import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.format.DisplayText;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 하루치 소개 행 → {@link DigestView} (02-architecture.md §6.3, planning/02 §4.1). 메일과 웹이 같은 함수를 쓴다.
 *
 * <p>섹션 나누기 ("새 레포" = 신규 진입 또는 재등장, 각 목록은 순위순):
 * <ul>
 *   <li>② {@code top10}: 탑10의 전체·변화 소개, 그리고 탑10 안 새 레포의 짧은 소개 한 줄</li>
 *   <li>③ {@code newRepos}: 탑10 밖 새 레포의 전체 소개</li>
 *   <li>③ {@code unanalyzed}: 탑10 밖 새 레포 중 짧은 소개로 바뀐 것</li>
 *   <li>④ {@code staying}: 새 레포가 아닌 탑10의 짧은 소개</li>
 * </ul>
 * 탑10 밖이면서 새 레포도 아닌 행은 정상 흐름에서 생기지 않으므로 싣지 않는다.
 */
@Component
public class DigestAssembler {

    private final String siteName;
    private final String baseUrl;

    public DigestAssembler(SiteView site) {
        this.siteName = site.name();
        this.baseUrl = site.baseUrl();
    }

    public DigestView assemble(LocalDate date, boolean preview, List<DigestRow> rows) {
        List<DigestRow> sorted = rows.stream().sorted(Comparator.comparingInt(DigestRow::rank)).toList();

        List<RepoCardView> top10 = new ArrayList<>();
        List<RepoCardView> newRepos = new ArrayList<>();
        List<RepoCardView> unanalyzed = new ArrayList<>();
        List<RepoCardView> staying = new ArrayList<>();
        RepoCardView first = null;

        for (DigestRow row : sorted) {
            CardKind kind = kindOf(row);
            if (kind == null) {
                continue;
            }
            RepoCardView card = card(row, date, kind);
            if (row.top10()) {
                if (kind == CardKind.SHORT && !row.newRepo()) {
                    staying.add(card);
                } else {
                    top10.add(card);
                }
            } else if (kind == CardKind.FULL) {
                newRepos.add(card);
            } else {
                unanalyzed.add(card);
            }
            if (first == null) {
                first = card; // 순위순이므로 Trending 1위(없으면 가장 높은 순위)
            }
        }

        int newCount = newRepos.size() + unanalyzed.size();
        int total = top10.size() + newCount + staying.size();
        String preheader = first == null ? null : DisplayText.preheader(first.hook(), first.fullName());

        return new DigestView(
                date,
                DisplayText.dateLabel(date),
                DisplayText.shortDateLabel(date),
                preview,
                DisplayText.subject(siteName, date, total),
                preheader,
                total,
                top10.size(), newCount, staying.size(),
                DisplayText.countSummary(top10.size(), newCount, staying.size()),
                List.copyOf(top10),
                List.copyOf(newRepos),
                List.copyOf(unanalyzed),
                List.copyOf(staying),
                baseUrl + "/archive",
                pageUrl(date));
    }

    /**
     * 카드 종류. 탑10 밖 새 레포가 짧은 소개면 UNANALYZED, 탑10 밖 기존 레포는 null(싣지 않음).
     */
    static CardKind kindOf(DigestRow row) {
        if (!row.top10() && !row.newRepo()) {
            return null;
        }
        return switch (row.volume()) {
            case FULL -> CardKind.FULL;
            case CHANGE -> row.top10() ? CardKind.CHANGE : CardKind.UNANALYZED;
            case SHORT -> row.top10() ? CardKind.SHORT : CardKind.UNANALYZED;
        };
    }

    /** 카드 1장. 종류에 맞지 않는 필드는 null로 비운다 (05-tickets.md §3 주석). */
    public RepoCardView card(DigestRow row, LocalDate date, CardKind kind) {
        DisplayText.RankChange change = DisplayText.rankChange(
                row.previousRank(), row.rank(), row.newEntry(), row.reentry());
        String anchorId = DisplayText.anchorId(row.owner(), row.name());
        boolean full = kind == CardKind.FULL;
        boolean changeCard = kind == CardKind.CHANGE;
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
                change.label(),
                change.trend(),
                DisplayText.badges(row.top10(), row.newEntry(), row.reentry()),
                row.todayStars() == null ? null : DisplayText.todayStars(row.todayStars()),
                row.totalStars() == null ? null : DisplayText.totalStars(row.totalStars()),
                DisplayText.ageLabel(row.githubCreatedAt(), date),
                DisplayText.streakLabel(row.top10(), row.top10StreakDays()),
                changeCard ? DisplayText.releaseLabel(row.releaseTag()) : null,
                full ? blankToNull(row.hook()) : null,
                full ? blankToNull(row.oneLiner()) : null,
                full ? blankToNull(row.easyExplanation()) : null,
                reason,
                reason == null ? null : blankToNull(row.evidenceText()),
                full ? blankToNull(row.detail()) : null,
                changeCard ? blankToNull(row.changeSummary()) : null);
    }

    private String pageUrl(LocalDate date) {
        return baseUrl + "/archive/" + date;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
