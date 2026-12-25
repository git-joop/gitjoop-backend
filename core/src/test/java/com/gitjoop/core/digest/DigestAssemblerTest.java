package com.gitjoop.core.digest;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.InlineKind;
import com.gitjoop.core.view.InlineSpan;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.ParagraphView;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * 수용 기준: 그날 소개 행을 순위순으로 모두 newRepos 한 목록에 싣고, 카드 종류는 최종 분량을 따른다.
 * 순위 변화·제목·미리보기 문구 (BE-016, 02-architecture.md §6.3, 04-ui-design.md §5.2).
 */
class DigestAssemblerTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);
    private final DigestAssembler assembler =
            new DigestAssembler(new SiteView("깃줍", "https://gitjoop.test", null, "Resend, Inc."));

    static DigestRow row(String name, int rank, Integer previousRank, IntroVolume volume) {
        return row(name, rank, previousRank, volume, EntryKind.FIRST);
    }

    static DigestRow row(String name, int rank, Integer previousRank, IntroVolume volume, EntryKind entryKind) {
        boolean full = volume == IntroVolume.FULL;
        return new DigestRow(
                1L,
                "o",
                name,
                rank,
                previousRank,
                volume,
                entryKind,
                DAY,
                null,
                null,
                null,
                full ? name + " hook" : null,
                full ? name + " 이름" : null,
                full ? "한 줄" : null,
                full ? "쉽게" : null,
                full ? "이유" : null,
                full ? "v1 릴리스 (11/24)" : null,
                full ? "자세히" : null,
                null,
                "Java",
                1234,
                45_200,
                Instant.parse("2022-03-01T00:00:00Z"));
    }

    /** 소개 행 10개, 3위·7위만 짧은 소개. 일부러 순서를 섞어 넘긴다. */
    private static List<DigestRow> tenRowsShortAt3And7() {
        List<DigestRow> rows = new ArrayList<>(IntStream.rangeClosed(1, 10)
                .mapToObj(r -> row("r" + r, r, r + 1, r == 3 || r == 7 ? IntroVolume.SHORT : IntroVolume.FULL))
                .toList());
        Collections.reverse(rows);
        return rows;
    }

    @Test
    void 소개_행_10개를_순위순_한_목록에_싣고_3위_7위만_SHORT다() {
        DigestView d = assembler.assemble(DAY, false, tenRowsShortAt3And7(), null);

        assertThat(d.newRepos()).extracting(RepoCardView::rank).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(d.newRepos())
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
        assertThat(d.newCount()).isEqualTo(10);
        assertThat(d.subject()).isEqualTo("[깃줍] 11/25 오늘 주운 레포 10개");
    }

    @Test
    void 순위와_이력으로_행을_빼지_않는다() {
        // 11위 밖 행, 직전 순위가 없는 행, 10개가 넘는 날도 있는 행을 모두 싣는다(선별은 규칙 한 곳, 02 §2.6)
        List<DigestRow> rows = new ArrayList<>(tenRowsShortAt3And7());
        rows.add(row("out-15", 15, null, IntroVolume.FULL));
        rows.add(row("out-11", 11, 30, IntroVolume.SHORT));

        DigestView d = assembler.assemble(DAY, false, rows, null);

        assertThat(d.newRepos()).extracting(RepoCardView::rank).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 15);
        assertThat(d.newCount()).isEqualTo(12);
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

        assertThat(d.newRepos().get(0).rankChange()).isEqualTo("▲2");
        assertThat(d.newRepos().get(0).trend()).isEqualTo(RankTrend.UP);
        assertThat(d.newRepos().get(1).rankChange()).isEqualTo("–");
        assertThat(d.newRepos().get(1).trend()).isEqualTo(RankTrend.SAME);
        assertThat(d.newRepos().get(2).rankChange()).isEqualTo("▼2");
        assertThat(d.newRepos().get(2).trend()).isEqualTo(RankTrend.DOWN);
        assertThat(d.newRepos().subList(3, 5)).allSatisfy(c -> {
            assertThat(c.rankChange()).isNull();
            assertThat(c.trend()).isNull();
        });
    }

    @Test
    void 제목은_newCount를_쓰고_미리보기_문구는_1위_hook() {
        DigestView d = assembler.assemble(DAY, true, tenRowsShortAt3And7(), null);

        assertThat(d.preheader()).isEqualTo("r1 hook");
        assertThat(d.preview()).isTrue();
        assertThat(d.dateLabel()).isEqualTo("11월 25일 (수)");
        assertThat(d.shortDateLabel()).isEqualTo("11/25");
        assertThat(d.archiveUrl()).isEqualTo("https://gitjoop.test/archive/dates");
        assertThat(d.pageUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25");
    }

    @Test
    void 첫째_레포가_짧은_소개면_오늘의_새_레포_문구() {
        DigestView shortFirst = assembler.assemble(
                DAY,
                false,
                List.of(row("first", 1, 1, IntroVolume.SHORT), row("second", 2, 3, IntroVolume.FULL)),
                null);
        assertThat(shortFirst.preheader()).isEqualTo("오늘의 새 레포: o/first");
    }

    /** 06 §6-2: 1위 행이 없는 날도 새로 들어온 레포 중 가장 높은 순위의 hook을 쓴다(BE-081). Trending 1위 이름은 소개 행이 없는 날만. */
    @Test
    void 미리보기_문구는_새로_들어온_레포_중_최고_순위_기준이다_소개_행이_없으면_Trending_1위() {
        List<DigestRow> noFirst =
                List.of(row("second", 2, null, IntroVolume.FULL), row("third", 3, null, IntroVolume.FULL));

        assertThat(assembler.assemble(DAY, false, noFirst, "o/first").preheader())
                .isEqualTo("second hook");
        assertThat(assembler.assemble(DAY, false, List.of(), "o/first").preheader())
                .isEqualTo("오늘의 새 레포: o/first");
        assertThat(assembler.assemble(DAY, false, List.of(), null).preheader())
                .as("1위 이름을 모르면 문구 없음")
                .isNull();

        // 1위가 실렸으면 넘긴 이름보다 실린 1위의 hook이 앞선다
        assertThat(assembler.assemble(DAY, false, tenRowsShortAt3And7(), "o/r1").preheader())
                .isEqualTo("r1 hook");
    }

    @Test
    void 카드는_종류에_맞는_필드만_채운다() {
        DigestView d = assembler.assemble(DAY, false, tenRowsShortAt3And7(), null);

        RepoCardView full = d.newRepos().getFirst();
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

        RepoCardView shortLine = d.newRepos().get(2);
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
                base.repoId(),
                base.owner(),
                base.name(),
                base.rank(),
                base.previousRank(),
                base.volume(),
                base.entryKind(),
                base.streakStartDate(),
                base.returnCount(),
                base.lastIntroDate(),
                base.newReleaseTag(),
                base.hook(),
                base.label(),
                base.oneLiner(),
                base.easyExplanation(),
                null,
                "남은 근거",
                base.detail(),
                base.detailDoc(),
                base.language(),
                1,
                1,
                null);

        RepoCardView card = assembler
                .assemble(DAY, false, List.of(noReason), null)
                .newRepos()
                .getFirst();
        assertThat(card.reason()).isNull();
        assertThat(card.evidenceText()).isNull();
        assertThat(card.ageLabel()).isNull();
    }

    @Test
    void 소개_행이_없으면_빈_목록이다() {
        DigestView d = assembler.assemble(DAY, false, List.of(), null);
        assertThat(d.newRepos()).isEmpty();
        assertThat(d.newCount()).isZero();
    }

    /** 06 §6-2(BE-103, DEC-43): 카드 표정은 1위만 CHEERING, 나머지는 없음. 최종 분량과 직전 순위는 보지 않는다. */
    @Test
    void 카드_표정은_1위만_CHEERING이고_나머지는_null이며_짧은_소개도_같다() {
        DigestView d = assembler.assemble(
                DAY,
                false,
                List.of(
                        row("first", 1, 2, IntroVolume.SHORT, EntryKind.RETURNED),
                        row("new-full", 2, null, IntroVolume.FULL),
                        row("new-short", 3, 4, IntroVolume.SHORT),
                        row("back-return", 4, null, IntroVolume.RETURN, EntryKind.RETURNED),
                        row("back-short", 5, 9, IntroVolume.SHORT, EntryKind.RETURNED)),
                null);

        assertThat(d.newRepos())
                .extracting(RepoCardView::kind)
                .containsExactly(CardKind.SHORT, CardKind.FULL, CardKind.SHORT, CardKind.RETURN, CardKind.SHORT);
        assertThat(d.newRepos())
                .extracting(RepoCardView::face)
                .containsExactly(MoleFace.CHEERING, null, null, null, null);
    }

    /** 06 §6-2(BE-103, DEC-43): 첫 성공 수집한 날도 1위만 CHEERING, 나머지는 없음. */
    @Test
    void 카드_표정_첫_성공_수집한_날도_1위만_CHEERING이다() {
        List<DigestRow> rows = IntStream.rangeClosed(1, 10)
                .mapToObj(r -> row("r" + r, r, null, r % 2 == 0 ? IntroVolume.SHORT : IntroVolume.FULL))
                .toList();

        DigestView d = assembler.assemble(DAY, false, rows, null);

        assertThat(d.newRepos().getFirst().face()).isEqualTo(MoleFace.CHEERING);
        assertThat(d.newRepos().subList(1, 10)).extracting(RepoCardView::face).containsOnlyNulls();
    }

    /** W10 소개 기록의 표정 규칙. 카드 표정은 같은 순위·구분이라도 1위만 있다(BE-103). */
    @Test
    void 소개_기록_표정_규칙은_카드와_다르다() {
        assertThat(DigestAssembler.logFace(1, EntryKind.FIRST)).isEqualTo(MoleFace.CHEERING);
        assertThat(DigestAssembler.logFace(1, EntryKind.RETURNED)).isEqualTo(MoleFace.CHEERING);
        assertThat(DigestAssembler.logFace(2, EntryKind.FIRST)).isEqualTo(MoleFace.SURPRISED);
        assertThat(DigestAssembler.logFace(2, EntryKind.RETURNED)).isEqualTo(MoleFace.RELIEVED);

        for (EntryKind kind : List.of(EntryKind.FIRST, EntryKind.RETURNED)) {
            assertThat(cardOf(row("one", 1, null, IntroVolume.FULL, kind)).face())
                    .isEqualTo(MoleFace.CHEERING);
            assertThat(cardOf(row("two", 2, null, IntroVolume.FULL, kind)).face())
                    .isNull();
        }
    }

    /** 06 §6-2(BE-103): 조립 밖에서 만든 카드(W10 가장 최근 소개)도 1위만 CHEERING이다. */
    @Test
    void 표정_조립_밖에서_만든_카드도_같은_규칙이다() {
        RepoCardView card = assembler.card(row("solo", 1, null, IntroVolume.FULL), DAY);
        assertThat(card.face()).isEqualTo(MoleFace.CHEERING);
        assertThat(assembler.card(row("solo", 4, null, IntroVolume.FULL), DAY).face())
                .isNull();
    }

    // ── 자세한 분석 새 형식 (BE-044, 02-architecture.md §6.6 ⑤) ──

    private static final String THREE_SECTIONS = """
            {"version":1,"sections":[
              {"title":"어떤 프로젝트인가요","paragraphs":["**Strata**는 `pip` 도구예요","둘째 문단"],"flow":null},
              {"title":"어떻게 쓰나요","paragraphs":["세 단계예요"],"flow":[
                {"name":"설치","description":"`pip install strata`로 설치해요"},
                {"name":"설정","description":"설정해요"},
                {"name":"실행","description":"**run**으로 실행해요"}]},
              {"title":"최근에 바뀐 점","paragraphs":["v2가 나왔어요"],"flow":null}]}""";

    private static DigestRow detailRow(IntroVolume volume, String detail, String detailDoc) {
        DigestRow base = row("x", 1, null, volume);
        return new DigestRow(
                base.repoId(),
                "owner",
                "name",
                base.rank(),
                base.previousRank(),
                base.volume(),
                base.entryKind(),
                base.streakStartDate(),
                base.returnCount(),
                base.lastIntroDate(),
                base.newReleaseTag(),
                base.hook(),
                base.label(),
                base.oneLiner(),
                base.easyExplanation(),
                base.reason(),
                base.evidenceText(),
                detail,
                detailDoc,
                base.language(),
                base.todayStars(),
                base.totalStars(),
                base.githubCreatedAt());
    }

    private RepoCardView cardOf(DigestRow row) {
        return assembler.assemble(DAY, false, List.of(row), null).newRepos().getFirst();
    }

    @Test
    void detail_doc이_있으면_번호_붙은_소제목과_흐름으로_detailView를_만들고_줄글은_null이다() {
        RepoCardView card = cardOf(detailRow(IntroVolume.FULL, "줄글", THREE_SECTIONS));

        assertThat(card.detail()).isNull();
        DetailView view = card.detailView();
        assertThat(view).isNotNull();
        assertThat(view.sections())
                .extracting(DetailSectionView::heading)
                .containsExactly("어떤 프로젝트인가요", "어떻게 쓰나요", "최근에 바뀐 점");
        assertThat(view.sections()).extracting(DetailSectionView::number).containsExactly("1", "2", "3");
        assertThat(view.sections())
                .extracting(DetailSectionView::anchorId)
                .containsExactly("owner--name:1", "owner--name:2", "owner--name:3");
        assertThat(view.sections().get(1).flow())
                .extracting(FlowStepView::number)
                .containsExactly("1", "2", "3");
        assertThat(view.sections().get(1).flow()).extracting(FlowStepView::name).containsExactly("설치", "설정", "실행");
        assertThat(view.sections().get(0).flow()).isEmpty();
        assertThat(view.sections().get(2).flow()).isEmpty();
        assertThat(view.sections().get(0).paragraphs())
                .extracting(ParagraphView::spans)
                .containsExactly(
                        List.of(
                                new InlineSpan(InlineKind.BOLD, "Strata"),
                                new InlineSpan(InlineKind.TEXT, "는 "),
                                new InlineSpan(InlineKind.CODE, "pip"),
                                new InlineSpan(InlineKind.TEXT, " 도구예요")),
                        List.of(new InlineSpan(InlineKind.TEXT, "둘째 문단")));
        assertThat(view.sections().get(1).flow().getFirst().description())
                .containsExactly(
                        new InlineSpan(InlineKind.CODE, "pip install strata"),
                        new InlineSpan(InlineKind.TEXT, "로 설치해요"));
    }

    @Test
    void 소제목_이름과_단계_이름은_꾸밈을_나누지_않고_글자_그대로다() {
        String doc = """
                {"version":1,"sections":[{"title":"**굵게** 제목","paragraphs":["a"],
                "flow":[{"name":"`설치`","description":"d"}]}]}""";

        DetailView view = cardOf(detailRow(IntroVolume.FULL, null, doc)).detailView();

        assertThat(view).isNotNull();
        assertThat(view.sections().getFirst().number()).isEqualTo("1");
        assertThat(view.sections().getFirst().heading()).isEqualTo("**굵게** 제목");
        assertThat(view.sections().getFirst().flow().getFirst().name()).isEqualTo("`설치`");
    }

    @Test
    void detail_doc이_없으면_줄글을_쓴다() {
        RepoCardView card = cardOf(detailRow(IntroVolume.FULL, "줄글", null));

        assertThat(card.detailView()).isNull();
        assertThat(card.detail()).isEqualTo("줄글");
    }

    @Test
    void detail_doc이_깨진_JSON이면_줄글을_쓴다() {
        RepoCardView card = cardOf(detailRow(IntroVolume.FULL, "줄글", "{"));

        assertThat(card.detailView()).isNull();
        assertThat(card.detail()).isEqualTo("줄글");
    }

    @Test
    void detail_doc의_소제목이_0개면_없는_것으로_보고_줄글을_쓴다() {
        RepoCardView card = cardOf(detailRow(IntroVolume.FULL, "줄글", "{\"version\":1,\"sections\":[]}"));

        assertThat(card.detailView()).isNull();
        assertThat(card.detail()).isEqualTo("줄글");
    }

    @Test
    void 둘_다_없으면_둘_다_null이다() {
        RepoCardView card = cardOf(detailRow(IntroVolume.FULL, null, null));

        assertThat(card.detailView()).isNull();
        assertThat(card.detail()).isNull();
    }

    @Test
    void 짧은_소개는_detail_doc이_있어도_둘_다_null이다() {
        RepoCardView card = cardOf(detailRow(IntroVolume.SHORT, "줄글", THREE_SECTIONS));

        assertThat(card.kind()).isEqualTo(CardKind.SHORT);
        assertThat(card.detailView()).isNull();
        assertThat(card.detail()).isNull();
    }

    /** BE-118: W1이 쓰는 4인자 assemble과 W10이 쓰는 card는 레포 상세 링크와 제목을 만들지 않는다. */
    @Test
    void 지난_소개_없이_부르면_레포_상세_링크와_제목이_null이다() {
        List<DigestRow> rows =
                List.of(row("new", 1, null, IntroVolume.FULL), row("stay", 2, 2, IntroVolume.LINE, EntryKind.STAYING));

        DigestView d = assembler.assemble(DAY, false, rows, null);

        assertThat(d.newRepos().getFirst().repoLink()).isNull();
        assertThat(d.stayRepos().getFirst().repoLink()).isNull();
        assertThat(d.stayRepos().getFirst().title()).isNull();
        assertThat(assembler.card(rows.getFirst(), DAY).repoLink()).isNull();
    }
}
