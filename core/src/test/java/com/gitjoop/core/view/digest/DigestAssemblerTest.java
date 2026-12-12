package com.gitjoop.core.view.digest;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * 수용 기준: 그날 소개 행을 순위순으로 모두 top10 한 목록에 싣고, 카드 종류는 최종 분량을 따른다.
 * 순위 변화·제목·미리보기 문구 (BE-016, 02-architecture.md §6.3, 04-ui-design.md §5.2).
 */
class DigestAssemblerTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);
    private final DigestAssembler assembler =
            new DigestAssembler(new SiteView("깃줍", "https://gitjoop.test", null, "Resend, Inc."));

    static DigestRow row(String name, int rank, Integer previousRank, IntroVolume volume) {
        boolean full = volume == IntroVolume.FULL;
        return new DigestRow(
                "o",
                name,
                rank,
                previousRank,
                volume,
                full ? name + " hook" : null,
                full ? "한 줄" : null,
                full ? "쉽게" : null,
                full ? "이유" : null,
                full ? "v1 릴리스 (11/24)" : null,
                full ? "자세히" : null,
                1234,
                45_200,
                Instant.parse("2022-03-01T00:00:00Z"));
    }

    /** 소개 행 10개, 3위·7위만 짧은 소개. 일부러 순서를 섞어 넘긴다. */
    private static List<DigestRow> tenRowsShortAt3And7() {
        List<DigestRow> rows = new ArrayList<>(IntStream.rangeClosed(1, 10)
                .mapToObj(r -> row("r" + r, r, r + 1, r == 3 || r == 7 ? IntroVolume.SHORT : IntroVolume.FULL))
                .toList());
        java.util.Collections.reverse(rows);
        return rows;
    }

    @Test
    void 소개_행_10개를_순위순_한_목록에_싣고_3위_7위만_SHORT다() {
        DigestView d = assembler.assemble(DAY, false, tenRowsShortAt3And7(), null);

        assertThat(d.top10()).extracting(RepoCardView::rank).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(d.top10())
                .extracting(RepoCardView::kind)
                .containsExactly(
                        CardKind.FULL,
                        CardKind.FULL,
                        CardKind.SHORT,
                        CardKind.FULL,
                        CardKind.FULL,
                        CardKind.FULL,
                        CardKind.SHORT,
                        CardKind.FULL,
                        CardKind.FULL,
                        CardKind.FULL);
        assertThat(d.totalCount()).isEqualTo(10);
        assertThat(d.subject()).isEqualTo("[깃줍] 11/25 오늘 주운 레포 10개");
    }

    @Test
    void 순위와_이력으로_행을_빼지_않는다() {
        // 11위 밖 행, 직전 순위가 없는 행, 10개가 넘는 날도 있는 행을 모두 싣는다(선별은 규칙 한 곳, 02 §2.6)
        List<DigestRow> rows = new ArrayList<>(tenRowsShortAt3And7());
        rows.add(row("out-15", 15, null, IntroVolume.FULL));
        rows.add(row("out-11", 11, 30, IntroVolume.SHORT));

        DigestView d = assembler.assemble(DAY, false, rows, null);

        assertThat(d.top10()).extracting(RepoCardView::rank).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 15);
        assertThat(d.totalCount()).isEqualTo(12);
        assertThat(d.subject()).isEqualTo("[깃줍] 11/25 오늘 주운 레포 12개");
    }

    @Test
    void 순위_변화_직전_순위가_없으면_null() {
        DigestView d = assembler.assemble(
                DAY,
                false,
                List.of(
                        row("up", 1, 3, IntroVolume.FULL),
                        row("same", 2, 2, IntroVolume.FULL),
                        row("down", 3, 1, IntroVolume.SHORT),
                        row("none", 4, null, IntroVolume.FULL),
                        row("none-short", 5, null, IntroVolume.SHORT)),
                null);

        assertThat(d.top10().get(0).rankChange()).isEqualTo("▲2");
        assertThat(d.top10().get(0).trend()).isEqualTo(RankTrend.UP);
        assertThat(d.top10().get(1).rankChange()).isEqualTo("–");
        assertThat(d.top10().get(1).trend()).isEqualTo(RankTrend.SAME);
        assertThat(d.top10().get(2).rankChange()).isEqualTo("▼2");
        assertThat(d.top10().get(2).trend()).isEqualTo(RankTrend.DOWN);
        assertThat(d.top10().subList(3, 5)).allSatisfy(c -> {
            assertThat(c.rankChange()).isNull();
            assertThat(c.trend()).isNull();
        });
    }

    @Test
    void 제목은_totalCount를_쓰고_미리보기_문구는_1위_hook() {
        DigestView d = assembler.assemble(DAY, true, tenRowsShortAt3And7(), null);

        assertThat(d.preheader()).isEqualTo("r1 hook");
        assertThat(d.preview()).isTrue();
        assertThat(d.dateLabel()).isEqualTo("11월 25일 (수)");
        assertThat(d.shortDateLabel()).isEqualTo("11/25");
        assertThat(d.archiveUrl()).isEqualTo("https://gitjoop.test/archive");
        assertThat(d.pageUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25");
    }

    @Test
    void 첫째_레포가_짧은_소개면_오늘의_1위_문구() {
        DigestView shortFirst = assembler.assemble(
                DAY,
                false,
                List.of(row("first", 1, 1, IntroVolume.SHORT), row("second", 2, 3, IntroVolume.FULL)),
                null);
        assertThat(shortFirst.preheader()).isEqualTo("오늘의 1위: o/first");
    }

    @Test
    void 미리보기_문구는_Trending_1위_기준이다_1위가_없으면_다른_레포의_hook을_쓰지_않는다() {
        List<DigestRow> noFirst =
                List.of(row("second", 2, null, IntroVolume.FULL), row("third", 3, null, IntroVolume.FULL));

        assertThat(assembler.assemble(DAY, false, noFirst, "o/first").preheader())
                .isEqualTo("오늘의 1위: o/first");
        assertThat(assembler.assemble(DAY, false, noFirst, null).preheader())
                .as("1위 이름을 모르면 문구 없음")
                .isNull();

        // 1위가 실렸으면 넘긴 이름보다 실린 1위의 hook이 앞선다
        assertThat(assembler.assemble(DAY, false, tenRowsShortAt3And7(), "o/r1").preheader())
                .isEqualTo("r1 hook");
    }

    @Test
    void 카드는_종류에_맞는_필드만_채운다() {
        DigestView d = assembler.assemble(DAY, false, tenRowsShortAt3And7(), null);

        RepoCardView full = d.top10().getFirst();
        assertThat(full.hook()).isEqualTo("r1 hook");
        assertThat(full.oneLiner()).isEqualTo("한 줄");
        assertThat(full.reason()).isEqualTo("이유");
        assertThat(full.evidenceText()).isEqualTo("v1 릴리스 (11/24)");
        assertThat(full.rankChange()).isEqualTo("▲1");
        assertThat(full.rankLabel()).isEqualTo("1위");
        assertThat(full.todayStars()).isEqualTo("+1,234");
        assertThat(full.totalStars()).isEqualTo("45.2k");
        assertThat(full.ageLabel()).isEqualTo("4년 차");
        assertThat(full.githubUrl()).isEqualTo("https://github.com/o/r1");
        assertThat(full.anchorId()).isEqualTo("o--r1");
        assertThat(full.detailUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25#o--r1");
        assertThat(full.repoPageUrl()).isEqualTo("/repos/o/r1");

        RepoCardView shortLine = d.top10().get(2);
        assertThat(shortLine.kind()).isEqualTo(CardKind.SHORT);
        assertThat(shortLine.hook()).isNull();
        assertThat(shortLine.oneLiner()).isNull();
        assertThat(shortLine.reason()).isNull();
        assertThat(shortLine.detail()).isNull();
        assertThat(shortLine.todayStars()).isEqualTo("+1,234");
        assertThat(shortLine.rankChange()).isEqualTo("▲1");
    }

    @Test
    void reason이_없으면_근거_문구도_없다() {
        DigestRow base = row("x", 1, null, IntroVolume.FULL);
        DigestRow noReason = new DigestRow(
                base.owner(),
                base.name(),
                base.rank(),
                base.previousRank(),
                base.volume(),
                base.hook(),
                base.oneLiner(),
                base.easyExplanation(),
                null,
                "남은 근거",
                base.detail(),
                1,
                1,
                null);

        RepoCardView card =
                assembler.assemble(DAY, false, List.of(noReason), null).top10().getFirst();
        assertThat(card.reason()).isNull();
        assertThat(card.evidenceText()).isNull();
        assertThat(card.ageLabel()).isNull();
    }

    @Test
    void 소개_행이_없으면_빈_목록이다() {
        DigestView d = assembler.assemble(DAY, false, List.of(), null);
        assertThat(d.top10()).isEmpty();
        assertThat(d.totalCount()).isZero();
    }

    /** 1위는 직전 순위가 없어도 HAPPY다 (BE-048, 02 §6.3). */
    @Test
    void 표정_1위는_직전_순위가_없어도_HAPPY다() {
        DigestView d = assembler.assemble(
                DAY,
                false,
                List.of(
                        row("new-first", 1, null, IntroVolume.FULL),
                        row("second", 2, 1, IntroVolume.FULL),
                        row("third", 3, 5, IntroVolume.SHORT)),
                null);

        assertThat(d.top10().getFirst().face()).isEqualTo(MoleFace.HAPPY);
    }

    /** 직전 순위가 있는 날: 직전 순위가 없는 2위 이하는 SURPRISED, 있는 카드는 BASIC. 짧은 소개 한 줄도 같다 (BE-048). */
    @Test
    void 표정_직전_순위가_없는_2위_이하는_SURPRISED_있으면_BASIC이다_짧은_소개도_같다() {
        DigestView d = assembler.assemble(
                DAY,
                false,
                List.of(
                        row("first", 1, 2, IntroVolume.FULL),
                        row("new-full", 2, null, IntroVolume.FULL),
                        row("new-short", 3, null, IntroVolume.SHORT),
                        row("kept-full", 4, 4, IntroVolume.FULL),
                        row("kept-short", 5, 9, IntroVolume.SHORT)),
                null);

        assertThat(d.top10())
                .extracting(RepoCardView::kind)
                .containsExactly(CardKind.FULL, CardKind.FULL, CardKind.SHORT, CardKind.FULL, CardKind.SHORT);
        assertThat(d.top10())
                .extracting(RepoCardView::face)
                .containsExactly(
                        MoleFace.HAPPY, MoleFace.SURPRISED, MoleFace.SURPRISED, MoleFace.BASIC, MoleFace.BASIC);
    }

    /** 모든 카드의 직전 순위가 없는 날(첫 성공 수집한 날)은 1위 HAPPY, 나머지 모두 BASIC (BE-048). */
    @Test
    void 표정_첫_성공_수집한_날은_1위_HAPPY_나머지_BASIC이다() {
        List<DigestRow> rows = IntStream.rangeClosed(1, 10)
                .mapToObj(r -> row("r" + r, r, null, r % 2 == 0 ? IntroVolume.SHORT : IntroVolume.FULL))
                .toList();

        DigestView d = assembler.assemble(DAY, false, rows, null);

        assertThat(d.top10()).extracting(RepoCardView::rankChange).containsOnlyNulls();
        assertThat(d.top10().getFirst().face()).isEqualTo(MoleFace.HAPPY);
        assertThat(d.top10().subList(1, 10)).extracting(RepoCardView::face).containsOnly(MoleFace.BASIC);
    }

    /** 1위만 직전 순위가 있고 나머지는 모두 없는 날은 첫 성공 수집한 날이 아니다: 2위 이하 SURPRISED (BE-048). */
    @Test
    void 표정_1위만_직전_순위가_있는_날은_2위_이하가_SURPRISED다_짧은_소개도_같다() {
        DigestView d = assembler.assemble(
                DAY,
                false,
                List.of(
                        row("new-short", 3, null, IntroVolume.SHORT),
                        row("new-full", 2, null, IntroVolume.FULL),
                        row("first", 1, 3, IntroVolume.FULL)),
                null);

        assertThat(d.top10())
                .extracting(RepoCardView::kind)
                .containsExactly(CardKind.FULL, CardKind.FULL, CardKind.SHORT);
        assertThat(d.top10())
                .extracting(RepoCardView::face)
                .containsExactly(MoleFace.HAPPY, MoleFace.SURPRISED, MoleFace.SURPRISED);
    }

    /** 1위 행이 없는 날도 첫 행의 직전 순위로 첫날 여부를 가른다: (2위, 1) BASIC, (3위, 없음) SURPRISED (BE-048). */
    @Test
    void 표정_1위_행이_없는_날은_직전_순위가_있으면_BASIC_없으면_SURPRISED다() {
        DigestView d = assembler.assemble(
                DAY, false, List.of(row("new", 3, null, IntroVolume.FULL), row("kept", 2, 1, IntroVolume.FULL)), null);

        assertThat(d.top10()).extracting(RepoCardView::rank).containsExactly(2, 3);
        assertThat(d.top10()).extracting(RepoCardView::face).containsExactly(MoleFace.BASIC, MoleFace.SURPRISED);
    }

    /** 규칙 한 곳(정적 메서드)의 모든 경우 (BE-048). */
    @Test
    void 표정_규칙() {
        assertThat(DigestAssembler.face(1, true, false)).isEqualTo(MoleFace.HAPPY);
        assertThat(DigestAssembler.face(1, false, false)).isEqualTo(MoleFace.HAPPY);
        assertThat(DigestAssembler.face(1, false, true)).isEqualTo(MoleFace.HAPPY);
        assertThat(DigestAssembler.face(2, false, false)).isEqualTo(MoleFace.SURPRISED);
        assertThat(DigestAssembler.face(2, true, false)).isEqualTo(MoleFace.BASIC);
        assertThat(DigestAssembler.face(2, false, true)).isEqualTo(MoleFace.BASIC);
    }

    /** digest 조립 밖에서 만든 카드(W10 가장 최근 소개 등)는 BASIC이다 (BE-048). */
    @Test
    void 표정_조립_밖에서_만든_카드는_BASIC이다() {
        RepoCardView card = assembler.card(row("solo", 1, null, IntroVolume.FULL), DAY, CardKind.FULL);
        assertThat(card.face()).isEqualTo(MoleFace.BASIC);
    }
}
