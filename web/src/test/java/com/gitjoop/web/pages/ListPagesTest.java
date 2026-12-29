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
import java.util.Objects;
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
        given(archive.archive(null)).willReturn(list);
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
                new ArchiveItemView(date, "12월 1일 (화)", "/archive/" + date, "1", "화", true, null, "새 저장소 없음", false);
        Document doc = dates(new ArchiveListView(
                List.of(new ArchiveMonthView("2026년 12월", List.of(item))), null, null, null, "/archive"));

        assertThat(doc.select(".day-row")).hasSize(1);
        assertThat(doc.select(".day-row__line")).isEmpty();
        assertThat(doc.select("main").text()).doesNotContain("null");
    }

    /** 달 이동의 네 경우(FE-057, DEC-58). 셋째가 "다음 달만"이다. */
    List<ArchiveListView> monthNavCases() {
        ArchiveListView both = samples.archive("month");
        ArchiveListView newerOnly = new ArchiveListView(
                both.months(), both.selectedMonth(), null, both.newerMonth(), both.repoArchiveUrl());
        return List.of(samples.archiveList(), samples.archive("many-months"), newerOnly, both);
    }

    @Test
    void W8의_달_이동은_갈_수_있는_쪽만_달_이름과_함께_있고_둘_다_없으면_nav가_없다() throws Exception {
        List<List<String>> expected = List.of(
                List.of(),
                List.of("이전 달 2026년 9월 → /archive/dates?month=2026-09"),
                List.of("다음 달 2026년 11월 → /archive/dates?month=2026-11"),
                List.of(
                        "이전 달 2026년 9월 → /archive/dates?month=2026-09",
                        "다음 달 2026년 11월 → /archive/dates?month=2026-11"));
        List<ArchiveListView> cases = monthNavCases();
        for (int i = 0; i < cases.size(); i++) {
            Document doc = dates(cases.get(i));
            assertThat(doc.select("main nav")).hasSize(expected.get(i).isEmpty() ? 0 : 1);
            assertThat(doc.select("main .month + nav.month-nav[aria-label=달 이동] > a").stream()
                            .map(a -> a.text() + " → " + a.attr("href")))
                    .containsExactlyElementsOf(expected.get(i));
            assertThat(doc.select("main .month-nav > :not(a)")).as("빈 요소").isEmpty();
        }
        assertThat(dates(samples.archiveEmpty()).select("main nav")).isEmpty();
    }

    @Test
    void W8의_다음_달은_한쪽만_있어도_오른쪽_칸이다() throws Exception {
        for (ArchiveListView list : monthNavCases()) {
            assertThat(dates(list)
                            .select(".month-nav__link--newer .month-nav__way")
                            .eachText())
                    .isEqualTo(list.newerMonth() == null ? List.of() : List.of("다음 달"));
        }
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.rule(css, ".month-nav"))
                .contains(
                        "display: grid;",
                        "grid-template-columns: repeat(2, minmax(0, 1fr));",
                        "column-gap: var(--space-4);");
        assertThat(RenderedCss.rule(css, ".month-nav__link--newer")).contains("grid-column: 2;", "text-align: right;");
        assertThat(RenderedCss.minWidth(css, "40em"))
                .as("좁은 화면에서도 두 칸이라 40em에서 다시 정하지 않는다")
                .doesNotContain(".month-nav");
    }

    @Test
    void W8의_달_이동은_선_위_48px_아래_24px_상자까지_32px이고_링크_높이가_44px_이상이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        Map<String, String> vars = RenderedCss.rootVariables(css);
        assertThat(RenderedCss.resolve(RenderedCss.declaration(css, ".month-nav", "margin-top"), vars))
                .isEqualTo("48px");
        assertThat(RenderedCss.resolve(RenderedCss.declaration(css, ".month-nav", "padding-top"), vars))
                .isEqualTo("24px");
        assertThat(RenderedCss.declaration(css, ".month-nav", "border-top"))
                .isEqualTo("var(--border-thin) solid var(--card-line)");
        assertThat(RenderedCss.resolve(
                        RenderedCss.declaration(css, ".burrow .month-nav + .archive-box", "margin-top"), vars))
                .isEqualTo("32px");
        assertThat(RenderedCss.declaration(css, ".month-nav__link", "min-height"))
                .isEqualTo("2.75rem");
        assertThat(RenderedCss.rule(css, ".month-nav__way"))
                .contains("color: var(--text-soft);", "font-size: 0.875rem;");
        assertThat(RenderedCss.rule(css, ".month-nav__month"))
                .contains(
                        "color: var(--ink-link);",
                        "font-size: 1.0625rem;",
                        "font-weight: 700;",
                        "text-decoration: underline;",
                        "white-space: nowrap;");
    }

    @Test
    void W8의_제목과_설명과_맨_아래_상자는_어느_달에서나_같다() throws Exception {
        for (ArchiveListView list : monthNavCases()) {
            Document doc = dates(list);
            assertThat(doc.select("main h1").text()).isEqualTo("날짜별 소개");
            assertThat(doc.select("main h1 + p").text()).isEqualTo("아침마다 주워서 메일로 보낸 저장소를 날짜별로 모아 뒀어요.");
            assertThat(doc.select("main .list-column > .archive-box:last-child").text())
                    .isEqualTo("이름이나 하는 일로 찾고 싶다면 저장소 아카이브");
        }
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
        assertThat(empty.select("> p").eachText()).containsExactly("아직 주운 저장소가 없어요. 첫 메일을 보내면 여기에 모아 둘게요.");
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
    void W11의_항목_14개와_내용이_그대로다() throws Exception {
        Document doc = open("/privacy");

        assertThat(doc.select("main h1 + p").text()).isEqualTo("깃줍은 메일을 보내고 문의를 받는 데 꼭 필요한 개인정보만 받고, 보관 기간이 끝나면 지워요.");
        assertThat(doc.select("main section.policy-item").eachAttr("id"))
                .containsExactly(
                        "items",
                        "purpose",
                        "retention",
                        "destruction",
                        "processor",
                        "transfer",
                        "third-party",
                        "safety",
                        "under-14",
                        "automatic",
                        "rights",
                        "contact",
                        "remedy",
                        "effective-date");
        assertThat(doc.select("main h2").eachText())
                .containsExactly(
                        "수집 항목",
                        "이용 목적",
                        "보관 기간",
                        "파기 절차와 방법",
                        "처리 위탁",
                        "국외 이전",
                        "제3자 제공",
                        "안전성 확보 조치",
                        "만 14세 미만",
                        "자동 수집",
                        "이용자 권리",
                        "개인정보 보호책임자",
                        "피해 구제",
                        "시행일");
        List<String> lines = doc.select("main .policy-item > h2 + .policy-item__body")
                .select("> p, > h3, > ul > li")
                .eachText();
        assertThat(lines.subList(0, lines.size() - 1))
                .containsExactly(
                        "구독할 때: 이메일 주소, 수집·이용 동의 일시",
                        "구독하는 동안 생기는 구독·발송 기록: 구독 상태와 시각, 인증·정기 메일 발송 기록, 반송 횟수",
                        "문의 메일을 보낼 때: 보낸 사람의 메일 주소, 문의 내용",
                        "문의 페이지로 보낼 때: 문의 종류, 내용, 받은 시각(이메일 주소는 받지 않아요)",
                        "구독: 깃줍 메일(인증 메일, 환영 메일, 정기 메일) 발송",
                        "문의 메일: 답변",
                        "문의 페이지: 보내 주신 의견으로 서비스 개선",
                        "구독하는 동안에만 보관해요. 수신 거부하면 바로 삭제해요.",
                        "24시간 안에 인증하지 않은 신청은 삭제해요.",
                        "메일이 영구 반송(없는 주소·도메인)되거나 스팸 신고가 오면 바로 삭제해요. 일시 반송이 3일 연속이면 삭제해요.",
                        "문의 메일은 답변을 마친 뒤 3개월 안에 삭제해요.",
                        "문의 페이지로 받은 내용은 받은 날부터 1년 보관한 뒤 삭제해요.",
                        "보관 기간이 끝나면 되살릴 수 없게 지워요.",
                        "구독 정보는 구독·발송 기록까지 앱이 데이터베이스에서 자동으로 지워요.",
                        "이메일 주소를 로그에 남기지 않아요.",
                        "문의 페이지로 받은 내용도 앱이 데이터베이스에서 자동으로 지우고, 로그에 남기지 않아요.",
                        "문의 메일은 운영자가 메일함과 휴지통에서 지워요.",
                        "종이로 보관하는 개인정보는 없어요.",
                        "메일 발송: Resend(Plus Five Five, Inc.)",
                        "웹사이트 연결과 보안, 문의 메일 전달: Cloudflare, Inc.",
                        "문의 메일 보관: Google LLC(Gmail)",
                        "메일 발송, 웹사이트 연결, 문의 답변에 필요한 개인정보 처리와 보관을 국외에 있는 아래 세 곳에 맡겨요.",
                        "법적 근거: 개인정보 보호법 제28조의8 제1항 제3호(계약 이행에 필요한 처리 위탁·보관)",
                        "메일을 보낼 때",
                        "이전받는 자: Resend(Plus Five Five, Inc.), privacy@resend.com",
                        "이전되는 국가: 미국",
                        "이전되는 항목: 이메일 주소, 메일 내용",
                        "이전 목적: 메일 발송",
                        "이전 시기와 방법: 메일을 보낼 때 네트워크로 전송",
                        "보관 기간: 위탁 계약 기간. 계약이 끝나면 90일 안에 삭제",
                        "거부 방법과 효과: 구독하지 않거나 수신 거부하면 돼요. 거부하면 메일을 받을 수 없어요.",
                        "웹사이트에 접속하거나 문의할 때",
                        "이전받는 자: Cloudflare, Inc., dpo@cloudflare.com",
                        "이전되는 국가: 미국 등 Cloudflare 서버가 있는 나라",
                        "이전되는 항목: IP 주소, 브라우저 정보, 구독 폼에 적은 이메일 주소, 문의 페이지에 적은 내용, 문의 메일의 주소와 내용",
                        "이전 목적: 웹사이트 연결과 보안, 문의 메일 전달",
                        "이전 시기와 방법: 웹사이트에 접속하거나 문의 페이지·문의 메일로 보낼 때 네트워크로 전송",
                        "보관 기간: Cloudflare의 개인정보 처리방침에 따름",
                        "거부 방법과 효과: 웹사이트에 접속하지 않으면 돼요. 거부하면 웹사이트, 구독, 문의 페이지를 이용할 수 없어요.",
                        "문의 메일을 보관할 때",
                        "이전받는 자: Google LLC, googlekrsupport@google.com",
                        "이전되는 국가: 미국 등 Google 데이터 센터가 있는 나라",
                        "이전되는 항목: 문의 메일의 주소와 내용",
                        "이전 목적: 문의 메일 보관과 답변",
                        "이전 시기와 방법: 문의 메일을 보낼 때 네트워크로 전송",
                        "보관 기간: 답변을 마친 뒤 3개월 안에 삭제",
                        "거부 방법과 효과: 문의 메일을 보내지 않으면 돼요. 거부하면 메일로 문의할 수 없어요.",
                        "제3자에게 제공하지 않아요.",
                        "개인정보는 운영자만 볼 수 있어요.",
                        "데이터베이스와 관리 페이지는 인터넷에 공개하지 않아요.",
                        "만 14세 미만은 구독할 수 없어요.",
                        "쿠키와 방문자 통계 도구를 쓰지 않아요.",
                        "메일을 열었는지, 링크를 눌렀는지 재지 않아요.",
                        "웹사이트에 연결할 때 IP 주소와 브라우저 정보가 Cloudflare를 거쳐요.",
                        "언제든 받으신 메일의 수신 거부 링크로 이메일 주소를 삭제할 수 있어요.",
                        "메일을 찾을 수 없거나 개인정보의 열람·정정·삭제·처리 정지를 원하면 아래 개인정보 보호책임자에게 메일로 요청해 주세요.",
                        "깃줍 개인정보 담당",
                        "운영자 연락처는 정식 발송을 시작하기 전에 이곳에 알려 드려요.",
                        "개인정보 침해를 상담하거나 신고하려면 아래 기관에 문의할 수 있어요.",
                        "개인정보 분쟁조정위원회: 1833-6972 (www.kopico.go.kr)",
                        "개인정보침해 신고센터: 118 (privacy.kisa.or.kr)",
                        "경찰청: 182 (ecrm.police.go.kr)");
        assertThat(lines.getLast()).as("시행일").matches("\\d{4}년 ([1-9]|1[0-2])월 ([1-9]|[12]\\d|3[01])일");
        assertThat(doc.select("main .policy-item__body").eachText())
                .as("p·h3·점 목록 밖에 글자가 없다")
                .containsExactlyElementsOf(doc.select("main .policy-item__body").stream()
                        .map(body -> String.join(
                                " ", body.select("> p, > h3, > ul > li").eachText()))
                        .toList());
        assertThat(doc.select("main a, main table")).isEmpty();
    }

    @Test
    void W11의_국외_이전은_법적_근거_다음에_받는_곳_셋이_일곱_줄씩이다() throws Exception {
        Element body = Objects.requireNonNull(open("/privacy").selectFirst("#transfer > .policy-item__body"));

        assertThat(body.children())
                .extracting(Element::tagName)
                .containsExactly("p", "p", "h3", "ul", "h3", "ul", "h3", "ul");
        assertThat(body.select("> p").get(1).text()).startsWith("법적 근거: ");
        for (Element list : body.select("> h3 + ul")) {
            assertThat(list.select("> li").eachText())
                    .extracting(line -> line.substring(0, line.indexOf(": ")))
                    .containsExactly("이전받는 자", "이전되는 국가", "이전되는 항목", "이전 목적", "이전 시기와 방법", "보관 기간", "거부 방법과 효과");
        }
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.rule(css, ".policy-item__subtitle"))
                .contains("margin: var(--space-5) 0 var(--space-1);", "font-size: 1rem;");
        assertThat(RenderedCss.declaration(css, ".policy-item__body", "overflow-wrap"))
                .isEqualTo("anywhere");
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
