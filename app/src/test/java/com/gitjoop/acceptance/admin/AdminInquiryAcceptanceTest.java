package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminInquiryListView;
import com.gitjoop.core.view.admin.AdminInquiryRowView;
import com.gitjoop.core.view.admin.AdminNotice;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;

/** BE-151, TE-045: 앱 전체와 실제 DB로 본 문의 보기 (F-062). */
@ExtendWith(OutputCaptureExtension.class)
class AdminInquiryAcceptanceTest extends AdminAcceptanceSupport {

    static final String SECRET = "secretcontent0101234";

    /** {@link #SECRET}이 로그에 없는지 보는 테스트에 섞이지 않게 TE-045의 문의는 다른 글자를 쓴다. */
    static final String TYPED = "표가 화면 밖으로 넘쳐요.";

    @Autowired
    InquiryService inquiries;

    /** 받는 개수 제한에 걸리지 않게 행을 바로 넣는다. */
    void givenInquiries(int count) {
        for (int i = 0; i < count; i++) {
            jdbc.update(
                    "insert into inquiry (kind, content, received_at) values ('BUG', ?, ?)",
                    SECRET + " " + i,
                    Timestamp.from(clock.instant()));
        }
    }

    static String unchecked(Page page) {
        return page.model("admin", AdminHeaderView.class).uncheckedInquiries();
    }

    static List<Long> ids(Page page) {
        return page.model("inquiries", AdminInquiryListView.class).rows().stream()
                .map(AdminInquiryRowView::id)
                .toList();
    }

    @Test
    @DisplayName("F-062: 확인하지 않은 문의 수가 모든 관리 화면의 모델에 있고 0건이면 null이다")
    void uncheckedCountOnEveryAdminScreen() throws Exception {
        givenNormalDay();
        LocalDate day = LocalDate.of(2026, 11, 24);
        runBatch(day);
        String runUrl = "/admin/runs/" + day;
        List<String> screens = List.of(
                "/admin",
                "/admin/runs",
                runUrl,
                runUrl + "/repos/" + repoOf(1) + "/input",
                "/admin/settings",
                "/admin/repos",
                "/admin/repos/" + repoOf(1),
                "/admin/inquiries");
        for (String path : screens) {
            Page page = adminGet(path);
            assertThat(page.status()).as(path).isEqualTo(200);
            assertThat(unchecked(page)).as(path).isNull();
        }

        givenInquiries(2);

        for (String path : screens) {
            assertThat(unchecked(adminGet(path))).as(path).isEqualTo("2");
        }
    }

    @Test
    @DisplayName("F-062: 확인하면 저장되고 수가 1 줄고, 취소하면 되돌아오며, 보던 거르기와 쪽으로 돌아간다")
    void checkAndUncheck(CapturedOutput output) throws Exception {
        givenInquiries(21);
        assertThat(ids(adminGet("/admin/inquiries?filter=unchecked&page=2"))).containsExactly(1L);

        Page redirect = adminPost("/admin/inquiries/1/checked", "checked", "true", "filter", "unchecked", "page", "2");
        assertThat(redirect.location())
                .isEqualTo("/admin/inquiries?filter=unchecked&page=2&notice=INQUIRY_CHECKED#inquiry-1");
        Page checked = follow(redirect);
        assertThat(checked.status()).isEqualTo(200);
        assertThat(checked.model().get("notice")).isEqualTo(AdminNotice.INQUIRY_CHECKED);
        assertThat(checked.html()).contains("문의를 확인함으로 표시했어요.").contains(SECRET);
        assertThat(ids(checked)).hasSize(20).doesNotContain(1L);
        assertThat(unchecked(checked)).isEqualTo("20");
        assertThat(count("select count(*) from inquiry where id = 1 and checked_at is not null"))
                .isEqualTo(1);

        Page unchecked = follow(adminPost("/admin/inquiries/1/checked", "checked", "false"));
        assertThat(unchecked(unchecked)).isEqualTo("21");
        assertThat(count("select count(*) from inquiry where checked_at is not null"))
                .isZero();
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("F-062: 1년 지난 문의는 확인 여부와 상관없이 지워지고, 지워진 번호는 404다")
    void expiredInquiriesAreDeletedEvenIfChecked(CapturedOutput output) throws Exception {
        givenInquiries(2);
        assertThat(adminPost("/admin/inquiries/1/checked", "checked", "true").status())
                .isEqualTo(303);
        clock.advance(Duration.ofDays(366));
        givenInquiries(1);

        assertThat(inquiries.deleteExpired()).isEqualTo(2);

        assertThat(ids(adminGet("/admin/inquiries"))).containsExactly(3L);
        assertThat(adminPost("/admin/inquiries/1/checked", "checked", "true").status())
                .isEqualTo(404);
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("F-062: /contact로 보낸 문의가 보이고, 화면의 버튼으로 확인하면 메뉴와 운영 현황의 건수가 줄어 0건이면 사라지고, 취소하면 돌아온다")
    void sentInquiriesAreCountedUntilChecked() throws Exception {
        assertCount(null);

        sendInquiry("opinion", "첫 문의 " + TYPED);
        sendInquiry("bug", "둘째 문의 " + TYPED);

        assertCount("2");
        String alertLink = adminGet("/admin")
                .document()
                .select("p.inquiry-alert a:matchesOwn(^문의 보기$)")
                .attr("href");
        assertThat(alertLink).isEqualTo("/admin/inquiries?filter=unchecked");
        Document list = adminGet(alertLink).document();
        assertThat(rows(list))
                .containsExactly(
                        List.of("2", "11/25 05:00", "오류 신고", "둘째 문의 " + TYPED, "확인 안 함"),
                        List.of("1", "11/25 05:00", "의견", "첫 문의 " + TYPED, "확인 안 함"));

        list = press(list, 2, "확인함으로 표시");
        assertCount("1");
        assertThat(rowIds(list)).as("보던 거르기 그대로").containsExactly("1");

        list = press(list, 1, "확인함으로 표시");
        assertCount(null);
        assertThat(rowIds(list)).isEmpty();
        assertThat(list.select("p.empty").eachText()).containsExactly("문의가 없어요.");

        list = press(adminGet("/admin/inquiries").document(), 2, "확인 취소");
        assertCount("1");
        assertThat(rows(list))
                .extracting(row -> row.getFirst() + " " + row.getLast())
                .containsExactly("2 확인 안 함", "1 확인함");
    }

    @Test
    @DisplayName("F-062: 거르기 다섯 가지의 링크를 열면 그 문의만 번호 큰 순서로 보이고 고른 거르기가 표시된다")
    void fiveFilters() throws Exception {
        givenInquiry("BUG", false);
        givenInquiry("OPINION", true);
        givenInquiry("OTHER", false);
        givenInquiry("BUG", true);
        assertThat(adminGet("/admin/inquiries")
                        .document()
                        .select("nav.filters a")
                        .eachText())
                .containsExactly("전체", "확인 안 함", "오류 신고", "의견", "기타");

        assertThat(rowIds(openFilter("전체"))).containsExactly("4", "3", "2", "1");
        assertThat(rowIds(openFilter("확인 안 함"))).containsExactly("3", "1");
        assertThat(rowIds(openFilter("오류 신고"))).containsExactly("4", "1");
        assertThat(rowIds(openFilter("의견"))).containsExactly("2");
        assertThat(rowIds(openFilter("기타"))).containsExactly("3");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "전체, BUG, false, , ",
        "확인 안 함, BUG, false, BUG, true",
        "오류 신고, BUG, false, OPINION, false",
        "의견, OPINION, true, OTHER, true",
        "기타, OTHER, false, BUG, false"
    })
    @DisplayName("F-062: 21건이면 첫 쪽에 20건과 다음 페이지 링크가 있고, 그 링크를 열면 고른 거르기 그대로 나머지 1건이 보인다")
    void nextPageKeepsTheFilter(String filter, String kind, boolean checked, String otherKind, Boolean otherChecked)
            throws Exception {
        List<String> newestFirst = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            if (otherKind != null) {
                givenInquiry(otherKind, otherChecked);
            }
            newestFirst.addFirst(Long.toString(givenInquiry(kind, checked)));
        }

        Document first = openFilter(filter);
        assertThat(rowIds(first)).isEqualTo(newestFirst.subList(0, 20));
        assertThat(first.select("nav.pager a[aria-label=이전 페이지]")).isEmpty();
        assertThat(currentPage(first)).containsExactly("1");

        Document second = adminGet(onlyLink(first, "다음 페이지")).document();
        assertThat(rowIds(second)).containsExactly(newestFirst.getLast());
        assertThat(chosenFilter(second)).containsExactly(filter);
        assertThat(currentPage(second)).containsExactly("2");
        assertThat(second.select("nav.pager a[aria-label=다음 페이지]")).isEmpty();

        Document back = adminGet(onlyLink(second, "이전 페이지")).document();
        assertThat(rowIds(back)).isEqualTo(newestFirst.subList(0, 20));
    }

    @Test
    @DisplayName("F-062: HTML이 든 내용은 적은 글자 그대로 보이고 요소가 되지 않는다")
    void htmlStaysText() throws Exception {
        String html = "</pre><script>alert(1)</script>\n<img src=x onerror=alert(1)> <b>굵게</b> &lt;i&gt;";
        sendInquiry("other", html);

        Document list = adminGet("/admin/inquiries").document();

        Element content = row(list, 1).selectFirst("td.inquiries__content");
        assertThat(content).isNotNull();
        assertThat(content.wholeText()).isEqualTo(html);
        assertThat(content.select("*").not("td, pre")).as("내용이 만든 요소").isEmpty();
        assertThat(list.select("script, [onerror]")).isEmpty();
    }

    @Test
    @DisplayName("F-033·F-062: 확인 표시 POST는 일반 포트에서 404이고 표시되지 않는다")
    void checkIsClosedOnTheNormalPort() throws Exception {
        sendInquiry("bug", TYPED);
        String path = "/admin/inquiries/1/checked";
        String checkedRows = "select count(*) from inquiry where checked_at is not null";

        MockHttpServletResponse response = mvc.perform(post(path)
                        .param("checked", "true")
                        .header(HttpHeaders.HOST, "localhost")
                        .header(HttpHeaders.ORIGIN, "http://localhost"))
                .andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(count(checkedRows)).isZero();
        assertThat(adminPost(path, "checked", "true").status()).as("관리 포트").isEqualTo(303);
        assertThat(count(checkedRows)).isEqualTo(1);
    }

    /** 일반 포트의 {@code /contact}로 보낸다. */
    private void sendInquiry(String kind, String content) throws Exception {
        MockHttpServletResponse response = mvc.perform(
                        post("/contact").param("kind", kind).param("content", content))
                .andReturn()
                .getResponse();
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader(HttpHeaders.LOCATION)).isEqualTo("/contact/sent");
    }

    /** 받는 개수 제한에 걸리지 않게 행을 바로 넣고 번호를 준다. */
    private long givenInquiry(String kind, boolean checked) {
        Timestamp now = Timestamp.from(clock.instant());
        return count(
                "insert into inquiry (kind, content, received_at, checked_at) values (?, ?, ?, ?) returning id",
                kind,
                TYPED,
                now,
                checked ? now : null);
    }

    /** 메뉴와 운영 현황의 건수. {@code null}이면 둘 다 없다. */
    private void assertCount(String expected) throws Exception {
        for (String path : List.of("/admin", "/admin/runs", "/admin/repos", "/admin/inquiries", "/admin/settings")) {
            Document screen = adminGet(path).document();
            assertThat(screen.select("nav.menu a[href=/admin/inquiries]").eachText())
                    .as("%s 메뉴", path)
                    .containsExactly(expected == null ? "문의" : "문의 %1$s 확인하지 않은 문의 %1$s건".formatted(expected));
        }
        List<String> alerts =
                adminGet("/admin").document().select("p.inquiry-alert span").eachText();
        assertThat(alerts)
                .as("운영 현황의 문의 알림")
                .isEqualTo(expected == null ? List.of() : List.of("확인하지 않은 문의가 %s건 있어요.".formatted(expected)));
    }

    /** 그 줄의 버튼을 눌러 폼에 그려진 값을 보내고, 이동한 화면을 연다. */
    private Document press(Document list, long id, String button) throws Exception {
        Element form = row(list, id).selectFirst("form[method=post]");
        assertThat(form).isNotNull();
        assertThat(form.select("button").eachText()).containsExactly(button);
        List<String> params = new ArrayList<>();
        for (Element input : form.select("input[name]")) {
            params.add(input.attr("name"));
            params.add(input.attr("value"));
        }
        Page moved = follow(adminPost(form.attr("action"), params.toArray(String[]::new)));
        assertThat(moved.status()).isEqualTo(200);
        return moved.document();
    }

    /** 거르기 링크를 그대로 연다. */
    private Document openFilter(String label) throws Exception {
        List<String> links = adminGet("/admin/inquiries").document().select("nav.filters a").stream()
                .filter(link -> link.text().equals(label))
                .map(link -> link.attr("href"))
                .toList();
        assertThat(links).as(label).hasSize(1);
        Document list = adminGet(links.getFirst()).document();
        assertThat(chosenFilter(list)).containsExactly(label);
        return list;
    }

    private static List<String> chosenFilter(Document list) {
        return list.select("nav.filters a[aria-current=true]").eachText();
    }

    private static List<String> currentPage(Document list) {
        return list.select("nav.pager a[aria-current=page]").eachText();
    }

    private static String onlyLink(Document list, String name) {
        List<String> links = list.select("nav.pager a[aria-label=" + name + "]").eachAttr("href");
        assertThat(links).as(name).hasSize(1);
        return links.getFirst();
    }

    private static Element row(Document list, long id) {
        Element row = list.getElementById("inquiry-" + id);
        assertThat(row).as("%d번 문의 줄", id).isNotNull();
        return row;
    }

    private static List<String> rowIds(Document list) {
        return list.select("table.inquiries tbody tr td:first-child").eachText();
    }

    /** 줄마다 번호, 받은 시각, 종류, 내용, 확인 상태. 상태 칸의 버튼 글자는 뺀다. */
    private static List<List<String>> rows(Document list) {
        return list.select("table.inquiries tbody tr").stream()
                .map(row -> row.select("td:not(.inquiries__status), td.inquiries__status > span")
                        .eachText())
                .toList();
    }
}
