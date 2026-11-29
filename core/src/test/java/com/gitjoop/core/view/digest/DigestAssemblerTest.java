package com.gitjoop.core.view.digest;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.BadgeView;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 수용 기준: 섹션 나누기·순서, 배지 순서, 제목·미리보기 문구 (BE-006).
 */
class DigestAssemblerTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);
    private final DigestAssembler assembler =
            new DigestAssembler(new SiteView("깃줍", "https://gitjoop.test", null, "Resend, Inc."));

    static DigestRow row(String name, int rank, boolean top10, boolean newEntry, boolean reentry, IntroVolume volume) {
        boolean full = volume == IntroVolume.FULL;
        return new DigestRow("o", name, rank, newEntry || reentry ? null : rank + 1, top10, newEntry, reentry,
                top10 ? 2 : 0, volume,
                full ? name + " hook" : null, full ? "한 줄" : null, full ? "쉽게" : null,
                full ? "이유" : null, full ? "v1 릴리스 (11/24)" : null, full ? "자세히" : null,
                volume == IntroVolume.CHANGE ? "바뀐 점" : null,
                1234, 45_200, Instant.parse("2022-03-01T00:00:00Z"),
                volume == IntroVolume.CHANGE ? "v2.1.0" : null);
    }

    /** 일부러 순위가 섞인 하루치 행. */
    private static List<DigestRow> mixedDay() {
        return List.of(
                row("stay9", 9, true, false, false, IntroVolume.SHORT),
                row("out-new-full-30", 30, false, true, false, IntroVolume.FULL),
                row("top-new-short-3", 3, true, true, false, IntroVolume.SHORT),
                row("out-reentry-short-27", 27, false, false, true, IntroVolume.SHORT),
                row("top-change-2", 2, true, false, false, IntroVolume.CHANGE),
                row("top-new-full-1", 1, true, true, false, IntroVolume.FULL),
                row("out-new-full-12", 12, false, false, true, IntroVolume.FULL),
                row("stay4", 4, true, false, false, IntroVolume.SHORT),
                row("out-new-short-11", 11, false, true, false, IntroVolume.SHORT),
                row("top-full-5", 5, true, false, false, IntroVolume.FULL));
    }

    @Test
    void 섹션을_나누고_각_목록은_순위순이다() {
        DigestView d = assembler.assemble(DAY, false, mixedDay());

        assertThat(d.top10()).extracting(RepoCardView::fullName)
                .containsExactly("o/top-new-full-1", "o/top-change-2", "o/top-new-short-3", "o/top-full-5");
        assertThat(d.top10()).extracting(RepoCardView::kind)
                .containsExactly(CardKind.FULL, CardKind.CHANGE, CardKind.SHORT, CardKind.FULL);
        assertThat(d.newRepos()).extracting(RepoCardView::fullName)
                .containsExactly("o/out-new-full-12", "o/out-new-full-30");
        assertThat(d.unanalyzed()).extracting(RepoCardView::fullName)
                .containsExactly("o/out-new-short-11", "o/out-reentry-short-27");
        assertThat(d.unanalyzed()).extracting(RepoCardView::kind).containsOnly(CardKind.UNANALYZED);
        assertThat(d.staying()).extracting(RepoCardView::fullName).containsExactly("o/stay4", "o/stay9");
        assertThat(d.staying()).extracting(RepoCardView::kind).containsOnly(CardKind.SHORT);
    }

    @Test
    void 탑10이면서_새_레포는_top10에_들어가고_배지는_탑10_신규_순서() {
        DigestView d = assembler.assemble(DAY, false, mixedDay());

        RepoCardView first = d.top10().getFirst();
        assertThat(first.badges()).extracting(BadgeView::label).containsExactly("탑10", "신규");
        RepoCardView shortNew = d.top10().get(2);
        assertThat(shortNew.badges()).extracting(BadgeView::label).containsExactly("탑10", "신규");
        assertThat(d.newRepos()).noneMatch(c -> c.fullName().startsWith("o/top"));
        assertThat(d.newRepos().getFirst().badges()).extracting(BadgeView::label).containsExactly("재등장");
    }

    @Test
    void 개수와_요약() {
        DigestView d = assembler.assemble(DAY, false, mixedDay());

        assertThat(d.top10Count()).isEqualTo(4);
        assertThat(d.newCount()).isEqualTo(4);
        assertThat(d.stayingCount()).isEqualTo(2);
        assertThat(d.totalCount()).isEqualTo(10);
        assertThat(d.countSummary()).isEqualTo("탑10 4 · 새로 등장 4 · 계속 머무는 2");
    }

    @Test
    void 제목은_totalCount를_쓰고_미리보기_문구는_1위_hook() {
        DigestView d = assembler.assemble(DAY, true, mixedDay());

        assertThat(d.subject()).isEqualTo("[깃줍] 11/25 오늘 주운 레포 10개");
        assertThat(d.preheader()).isEqualTo("top-new-full-1 hook");
        assertThat(d.preview()).isTrue();
        assertThat(d.dateLabel()).isEqualTo("11월 25일 (수)");
        assertThat(d.shortDateLabel()).isEqualTo("11/25");
        assertThat(d.archiveUrl()).isEqualTo("https://gitjoop.test/archive");
        assertThat(d.pageUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25");
    }

    @Test
    void 첫째_레포에_hook이_없으면_오늘의_1위_문구() {
        DigestView change = assembler.assemble(DAY, false, List.of(
                row("first", 1, true, false, false, IntroVolume.CHANGE),
                row("second", 2, true, true, false, IntroVolume.FULL)));
        assertThat(change.preheader()).isEqualTo("오늘의 1위: o/first");

        DigestView shortFirst = assembler.assemble(DAY, false, List.of(
                row("first", 1, true, false, false, IntroVolume.SHORT)));
        assertThat(shortFirst.preheader()).isEqualTo("오늘의 1위: o/first");
        assertThat(shortFirst.subject()).isEqualTo("[깃줍] 11/25 오늘 주운 레포 1개");
        assertThat(shortFirst.countSummary()).isEqualTo("계속 머무는 1");
    }

    @Test
    void 미리보기_문구는_Trending_1위_기준이다_1위가_없으면_다른_레포의_hook을_쓰지_않는다() {
        List<DigestRow> noFirst = List.of(
                row("second", 2, true, true, false, IntroVolume.FULL),
                row("third", 3, true, true, false, IntroVolume.FULL));

        assertThat(assembler.assemble(DAY, false, noFirst, "o/first").preheader())
                .isEqualTo("오늘의 1위: o/first");
        assertThat(assembler.assemble(DAY, false, noFirst).preheader())
                .as("1위 이름을 모르면 문구 없음").isNull();

        // 1위가 실렸으면 넘긴 이름보다 실린 1위의 hook이 앞선다
        assertThat(assembler.assemble(DAY, false, mixedDay(), "o/top-new-full-1").preheader())
                .isEqualTo("top-new-full-1 hook");
    }

    @Test
    void 탑10_밖_새_레포의_변화_소개는_분석_못_한_한_줄이다() {
        DigestView d = assembler.assemble(DAY, false, List.of(
                row("out-new-change-15", 15, false, true, false, IntroVolume.CHANGE)));
        assertThat(d.unanalyzed()).extracting(RepoCardView::kind).containsExactly(CardKind.UNANALYZED);
        assertThat(d.newRepos()).isEmpty();
        assertThat(d.top10()).isEmpty();
    }

    @Test
    void 카드는_종류에_맞는_필드만_채운다() {
        DigestView d = assembler.assemble(DAY, false, mixedDay());

        RepoCardView full = d.top10().getFirst();
        assertThat(full.hook()).isEqualTo("top-new-full-1 hook");
        assertThat(full.evidenceText()).isEqualTo("v1 릴리스 (11/24)");
        assertThat(full.releaseLabel()).isNull();
        assertThat(full.changeSummary()).isNull();
        assertThat(full.rankChange()).isEqualTo("첫 등장");
        assertThat(full.rankLabel()).isEqualTo("1위");
        assertThat(full.todayStars()).isEqualTo("+1,234");
        assertThat(full.totalStars()).isEqualTo("45.2k");
        assertThat(full.ageLabel()).isEqualTo("4년 차");
        assertThat(full.streakLabel()).isEqualTo("2일 연속 탑10");
        assertThat(full.githubUrl()).isEqualTo("https://github.com/o/top-new-full-1");
        assertThat(full.anchorId()).isEqualTo("o--top-new-full-1");
        assertThat(full.detailUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25#o--top-new-full-1");
        assertThat(full.repoPageUrl()).isEqualTo("/repos/o/top-new-full-1");

        RepoCardView change = d.top10().get(1);
        assertThat(change.releaseLabel()).isEqualTo("새 릴리스 v2.1.0");
        assertThat(change.changeSummary()).isEqualTo("바뀐 점");
        assertThat(change.hook()).isNull();
        assertThat(change.rankChange()).isEqualTo("▲1");

        RepoCardView unanalyzed = d.unanalyzed().getFirst();
        assertThat(unanalyzed.hook()).isNull();
        assertThat(unanalyzed.streakLabel()).isNull();
        assertThat(unanalyzed.badges()).extracting(BadgeView::label).containsExactly("신규");
    }

    @Test
    void reason이_없으면_근거_문구도_없다() {
        DigestRow base = row("x", 15, false, true, false, IntroVolume.FULL);
        DigestRow noReason = new DigestRow(base.owner(), base.name(), base.rank(), base.previousRank(), base.top10(),
                base.newEntry(), base.reentry(), base.top10StreakDays(), base.volume(), base.hook(), base.oneLiner(),
                base.easyExplanation(), null, "남은 근거", base.detail(), null, 1, 1, null, null);

        RepoCardView card = assembler.assemble(DAY, false, List.of(noReason)).newRepos().getFirst();
        assertThat(card.reason()).isNull();
        assertThat(card.evidenceText()).isNull();
        assertThat(card.ageLabel()).isNull();
    }

    @Test
    void 빈_섹션은_빈_목록이다() {
        DigestView d = assembler.assemble(DAY, false, List.of(row("a", 1, true, false, false, IntroVolume.FULL)));
        assertThat(d.newRepos()).isEmpty();
        assertThat(d.unanalyzed()).isEmpty();
        assertThat(d.staying()).isEmpty();
        assertThat(d.countSummary()).isEqualTo("탑10 1");
    }
}
