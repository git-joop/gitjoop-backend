package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.ArchiveMonthView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-040 수용 기준: W8 날짜별 목록과 W11 처리방침의 땅굴 모양 (04 §7.5·§7.8, DESIGN §11.7). */
@WebSliceTest
class ListPagesTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ArchiveQueryService archive;

    final ArchiveSamples samples = new ArchiveSamples("https://gitjoop.test");

    Document open(String path) throws Exception {
        return Jsoup.parse(mvc.perform(get(path))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
    }

    Document dates(ArchiveListView list) throws Exception {
        given(archive.archive()).willReturn(list);
        return open("/archive/dates");
    }

    @Test
    void W8과_W11은_땅굴_머리_띠와_땅_띠가_있고_링크_글에_화살표가_없다() throws Exception {
        for (Document doc : List.of(dates(samples.archiveList()), dates(samples.archiveEmpty()), open("/privacy"))) {
            assertThat(doc.body().classNames()).containsExactly("burrow", "burrow--read");
            assertThat(doc.select("main h1")).hasSize(1);
            assertThat(doc.select("main > .burrow-head h1 + p.burrow-head__lead"))
                    .hasSize(1);
            assertThat(doc.selectFirst("main > .burrow-head")
                            .nextElementSibling()
                            .classNames())
                    .contains("scene--strip");
            assertThat(doc.select("a").eachText())
                    .allSatisfy(text -> assertThat(text).doesNotContain("→", "←", "↗"));
        }
    }

    @Test
    void W8은_달마다_제목과_날짜_목록이_있고_줄마다_날짜_칸_링크_개수_한_줄이_있다() throws Exception {
        ArchiveListView list = samples.archiveList();
        Document doc = dates(list);

        assertThat(doc.select("main h2").eachText())
                .containsExactlyElementsOf(
                        list.months().stream().map(ArchiveMonthView::label).toList());
        assertThat(doc.select("main .empty-state")).isEmpty();
        List<Element> months = doc.select("main section.month");
        assertThat(months).hasSameSizeAs(list.months());
        for (int m = 0; m < months.size(); m++) {
            List<ArchiveItemView> items = list.months().get(m).items();
            List<Element> rows = months.get(m).select("> h2 + ul > li");
            assertThat(rows).hasSameSizeAs(items);
            for (int i = 0; i < rows.size(); i++) {
                ArchiveItemView item = items.get(i);
                Element row = rows.get(i);
                Element cell = row.selectFirst("> .day-cell");
                assertThat(cell.attr("aria-hidden")).isEqualTo("true");
                assertThat(cell.text()).isEqualTo(item.dayLabel() + " " + item.weekdayLabel());
                assertThat(cell.select("a")).isEmpty();
                Element link = row.selectFirst("a");
                assertThat(row.select("a")).hasSize(1);
                assertThat(link.attr("href")).isEqualTo("/archive/" + item.date());
                assertThat(link.text()).isEqualTo(item.dateLabel());
                Element count = row.selectFirst(".day-row__count");
                assertThat(count.text()).isEqualTo(item.countLabel());
                assertThat(count.hasClass("day-row__count--new")).isEqualTo(item.hasNew());
                assertThat(row.select(".day-row__line").text()).isEqualTo(item.headline());
            }
        }
    }

    @Test
    void W8의_가장_최근_날만_칸_색이_다르다() throws Exception {
        Document doc = dates(samples.archiveList());

        assertThat(doc.select("main .seat--lead")).hasSize(1);
        assertThat(doc.select("main .day-row").first().select("> .seat--lead")).hasSize(1);
        assertThat(RenderedCss.declaration(RenderedCss.publicPage(mvc), ".seat--lead", "background"))
                .isEqualTo("var(--seat-lead)");
    }

    @Test
    void W8의_한_줄_소개가_없는_날은_빈_줄을_그리지_않는다() throws Exception {
        LocalDate date = LocalDate.of(2026, 12, 1);
        ArchiveItemView item =
                new ArchiveItemView(date, "12월 1일 (화)", "/archive/" + date, "1", "화", true, null, "새 레포 없음", false);
        Document doc =
                dates(new ArchiveListView(List.of(new ArchiveMonthView("2026년 12월", List.of(item))), "/archive"));

        assertThat(doc.select(".day-row")).hasSize(1);
        assertThat(doc.select(".day-row__line")).isEmpty();
        assertThat(doc.select("main").text()).doesNotContain("null");
    }

    @Test
    void W8의_굴길은_날짜_칸_가운데의_7px_선이고_달의_마지막_날_아래에는_없다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(css).contains(".day-row:not(:last-child)::after {").doesNotContain(".day-row::after");
        assertThat(RenderedCss.rule(css, ".day-row:not(:last-child)::after"))
                .contains(
                        "grid-area: 2 / 1;",
                        "justify-self: center;",
                        "width: var(--border-tunnel);",
                        "background: var(--seat);");
    }

    /** 자리를 적지 않으면 선이 없는 마지막 줄에서 날짜 칸과 글의 열이 뒤바뀐다. */
    @Test
    void W8의_날짜_칸은_왼쪽_열이고_글은_오른쪽_열이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.declaration(css, ".seat.day-cell", "grid-area")).isEqualTo("1 / 1");
        assertThat(RenderedCss.declaration(css, ".day-row__body", "grid-area")).isEqualTo("1 / 2 / span 2");
    }

    @Test
    void W8의_줄_사이는_40em_미만_32px_이상_48px이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        Map<String, String> vars = RenderedCss.rootVariables(css);
        String wide = RenderedCss.minWidth(css, "40em");
        for (Map.Entry<String, String> gap : Map.of(
                        ".day-row:not(:last-child)::after", "min-height",
                        ".day-row:not(:last-child) .day-row__body", "padding-bottom")
                .entrySet()) {
            assertThat(RenderedCss.resolve(RenderedCss.declaration(css, gap.getKey(), gap.getValue()), vars))
                    .as(gap.getKey())
                    .isEqualTo("32px");
            assertThat(RenderedCss.resolve(RenderedCss.declaration(wide, gap.getKey(), gap.getValue()), vars))
                    .as(gap.getKey())
                    .isEqualTo("48px");
        }
    }

    @Test
    void W8과_W11의_본문_폭은_list_column_하나가_최대_50rem으로_좁힌다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.declaration(css, ".list-column", "max-width")).isEqualTo("50rem");
        assertThat(Pattern.compile("\\.list-column[^{}]*\\{[^}]*max-width")
                        .matcher(css)
                        .results())
                .as("40em·60em 블록에서 폭을 다시 정하지 않는다")
                .hasSize(1);
        for (Document doc : List.of(dates(samples.archiveList()), dates(samples.archiveEmpty()), open("/privacy"))) {
            assertThat(doc.select("main .list-column")).hasSize(1);
        }
    }

    @Test
    void 빈_상태의_줍더지_칸은_190x140이고_모서리가_36px이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.rule(css, ".seat.seat--wide"))
                .contains("width: 11.875rem;", "aspect-ratio: 19 / 14;", "border-radius: var(--radius-seat-wide);");
        assertThat(RenderedCss.declaration(css, ".seat--wide .seat__img", "width"))
                .isEqualTo("8.75rem");
    }

    @Test
    void W8에_공개된_날이_없으면_달이_없고_졸린_줍더지와_안내와_구독하기가_있다() throws Exception {
        Document doc = dates(samples.archiveEmpty());

        assertThat(doc.select("main h2, main .month, main .day-row")).isEmpty();
        Element empty = doc.selectFirst("main .empty-state");
        assertThat(empty.select("> .seat--wide > img").attr("src")).isEqualTo("/brand/svg/mole-04-sleepy.svg");
        assertThat(empty.select("> p").eachText()).containsExactly("아직 보낸 메일이 없어요. 첫 메일이 나가면 여기에 모아 둘게요.");
        assertThat(empty.select("> a.button").text()).isEqualTo("구독하기");
        assertThat(empty.select("> a.button").attr("href")).isEqualTo("/subscribe");
        assertThat(doc.select("main .archive-box")).hasSize(1);
    }

    @Test
    void 빈_상태는_40em부터_왼쪽_정렬이고_미만은_가운데다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        String wide = RenderedCss.minWidth(css, "40em");
        assertThat(RenderedCss.declaration(css, ".burrow .empty-state", "text-align"))
                .isEqualTo("center");
        assertThat(RenderedCss.declaration(css, ".burrow .empty-state .seat", "margin"))
                .isEqualTo("0 auto var(--space-4)");
        assertThat(RenderedCss.declaration(wide, ".burrow .empty-state", "text-align"))
                .isEqualTo("left");
        assertThat(RenderedCss.declaration(wide, ".burrow .empty-state .seat", "margin-inline"))
                .isEqualTo("0");
    }

    @Test
    void 땅_띠_아래_간격은_공통_규칙만_쓴다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        for (String scope : List.of(css, RenderedCss.minWidth(css, "40em"))) {
            assertThat(RenderedCss.rule(scope, ".list-column"))
                    .doesNotContain("padding:", "padding-block", "padding-top", "margin");
        }
        assertThat(RenderedCss.declaration(css, ".policy-item:first-child", "padding-top"))
                .isEqualTo("0");
        assertThat(RenderedCss.declaration(css, ".burrow .empty-state", "padding"))
                .isEqualTo("0");
        for (Document doc : List.of(dates(samples.archiveList()), dates(samples.archiveEmpty()), open("/privacy"))) {
            assertThat(doc.select("main > .scene--strip + .wrap > .list-column:only-child > section:first-child"))
                    .hasSize(1);
        }
    }

    @Test
    void W11의_항목_8개와_내용이_그대로다() throws Exception {
        Document doc = open("/privacy");

        assertThat(doc.select("main h1 + p").text()).isEqualTo("깃줍은 메일을 보내는 데 꼭 필요한 개인정보만 받고, 구독하는 동안에만 보관해요.");
        assertThat(doc.select("main section.policy-item").eachAttr("id"))
                .containsExactly(
                        "items", "purpose", "retention", "processor", "transfer", "third-party", "rights", "contact");
        assertThat(doc.select("main h2").eachText())
                .containsExactly("수집 항목", "이용 목적", "보관 기간", "처리 위탁", "국외 이전", "제3자 제공", "이용자 권리", "문의처");
        assertThat(doc.select("main .policy-item > h2 + .policy-item__body > p, main .policy-item__body > ul > li")
                        .eachText())
                .containsExactly(
                        "이메일 주소, 수집·이용 동의 일시",
                        "깃줍 메일(인증 메일, 환영 메일, 정기 메일) 발송",
                        "구독하는 동안에만 보관해요. 수신 거부하면 바로 삭제해요.",
                        "24시간 안에 인증하지 않은 신청은 삭제해요.",
                        "메일이 영구 반송(없는 주소·도메인)되거나 스팸 신고가 오면 바로 삭제해요. 일시 반송이 3일 연속이면 삭제해요.",
                        "메일 발송: Resend, Inc.",
                        "이전받는 자: Resend, Inc.",
                        "이전되는 국가: 미국",
                        "이전되는 항목: 이메일 주소",
                        "이전 목적: 메일 발송",
                        "이전 시기와 방법: 메일을 보낼 때 네트워크로 전송",
                        "보관 기간: 위탁 계약에 따름",
                        "제3자에게 제공하지 않아요.",
                        "언제든 받으신 메일의 수신 거부 링크로 이메일 주소를 삭제할 수 있어요.",
                        "운영자 연락처는 정식 발송을 시작하기 전에 이곳에 알려 드려요.");
    }

    @Test
    void W11의_항목_이름은_자간이_보통이다() throws Exception {
        assertThat(RenderedCss.declaration(RenderedCss.publicPage(mvc), ".policy-item__title", "letter-spacing"))
                .isEqualTo("normal");
    }

    @Test
    void W11은_60em부터_왼쪽_항목_이름과_오른쪽_내용_두_칸이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.rule(RenderedCss.minWidth(css, "60em"), ".policy-item"))
                .contains("display: grid;", "grid-template-columns: 14.5rem minmax(0, 1fr);");
        assertThat(RenderedCss.rule(css, ".policy-item")).doesNotContain("grid");
        assertThat(RenderedCss.rule(RenderedCss.minWidth(css, "40em"), ".policy-item"))
                .doesNotContain("grid");
    }
}
