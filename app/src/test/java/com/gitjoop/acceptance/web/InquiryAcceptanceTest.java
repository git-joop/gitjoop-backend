package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.RecordingOperatorAlerts.Alert;
import com.gitjoop.batch.schedule.InquiryCleanup;
import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.port.AlertType;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jsoup.Connection.KeyVal;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.jsoup.parser.Parser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * TE-043: 문의 페이지 인수 테스트 (F-059, F-030, DEC-62, planning/02 §4.7·§5.1, design/02 §4.7, design/04 §7.8·§7.10).
 *
 * <p>문의는 {@link ContactForm}으로 화면에 그려진 폼을 채워 보낸다. 보내는 이름과 값은 브라우저처럼 그 폼에서 읽는다.
 * 보내는 내용에는 모두 {@link #MARK}를 넣고, 테스트마다 끝에 앱 로그에 그 글자가 없는지 본다.
 * 실제 서버에서 깨진 폼과 저장 실패의 로그는 {@code logging/InquiryContentLogTest}가 본다.
 */
@DisplayName("문의 페이지")
@ExtendWith(OutputCaptureExtension.class)
class InquiryAcceptanceTest extends WebAcceptanceSupport {

    /** 인코딩이 필요 없는 글자만 써서 로그에 어떤 모양으로 남아도 찾는다. */
    private static final String MARK = "inquirymark7319";

    private static final String BUG = "오류 신고";
    private static final String OPINION = "의견";
    private static final String OTHER = "기타";

    private static final String EMPTY = "내용을 적어 주세요.";
    private static final String TOO_LONG = "1,000자까지 적을 수 있어요.";
    private static final String LIMIT = "지금은 문의를 더 받을 수 없어요. 나중에 다시 보내 주세요.";

    @Autowired
    InquiryService inquiries;

    private int outputBefore;

    /** 앞 테스트가 실패하면 {@code MockMvc}가 그 요청을 콘솔에 찍으므로, 이 테스트가 시작한 뒤의 출력만 본다. */
    @BeforeEach
    void 앞_테스트의_출력을_뺀다(CapturedOutput output) {
        outputBefore = output.getAll().length();
    }

    @AfterEach
    void 앱_로그에_문의_내용이_없다(CapturedOutput output) {
        assertThat(output.getAll().substring(outputBefore)).as("앱 로그").doesNotContain(MARK);
    }

    // ── 길, 보내기, 알림 ────────────────────────────────────────────

    @Test
    @DisplayName("길: 첫 화면 꼬리말의 문의하기로 열리고, 오류 신고가 골라져 있고, 이메일 주소 칸이 없다")
    void openFromTheFooter() throws Exception {
        List<String> links = Jsoup.parse(open("/").html())
                .select("footer a:matchesOwn(^문의하기$)")
                .eachAttr("href");
        assertThat(links).containsExactly("/contact");

        Page page = open(links.getFirst());

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.view()).isEqualTo("pages/contact");
        ContactForm form = new ContactForm(page);
        assertThat(form.kinds()).containsExactly(BUG, OPINION, OTHER);
        assertThat(form.chosen()).containsExactly(BUG);
        assertThat(form.content()).isEmpty();
        assertThat(form.errors()).isEmpty();
        assertThat(form.form.select("input, textarea, select").eachAttr("name"))
                .as("폼의 칸 이름: 종류 3개, 내용, 숨은 칸")
                .containsExactly("kind", "kind", "kind", "content", "website");
        assertThat(form.form.select("input[type=email], [autocomplete=email]"))
                .as("이메일 주소 칸")
                .isEmpty();
    }

    @Test
    @DisplayName("보내기: 화면의 폼을 채워 보내면 잘 받았어요가 보이고, DB 1행에 번호·종류·내용·받은 시각만 있다")
    void sendStoresOnlyFourValues() throws Exception {
        LocalDateTime at = LocalDateTime.of(2026, 12, 31, 0, 30);
        clock.set(at);

        assertReceived(send(newForm().choose(OPINION).write(MARK + " 첫 줄\n둘째 줄")));

        Map<String, Object> row = jdbc.queryForMap("select * from inquiry");
        assertThat(row)
                .containsEntry("id", 1L)
                .containsEntry("kind", "OPINION")
                .containsEntry("content", MARK + " 첫 줄\n둘째 줄")
                .containsEntry("received_at", Timestamp.from(clock.instant()));
        // checked_at은 운영자의 확인 표시다(design/02 §4, F-062). BE-151이 더하기 전에는 없다.
        assertThat(row.keySet()).as("문의 표의 칸").isSubsetOf("id", "kind", "content", "received_at", "checked_at");
        assertThat(row.get("checked_at")).as("막 받은 문의의 확인 표시").isNull();
    }

    @Test
    @DisplayName("알림: 저장할 때마다 새 문의 알림이 1통 오고, 종류와 그 행의 번호만 있고 내용이 없다")
    void alertCarriesKindAndNumberOnly() throws Exception {
        clock.set(LocalDateTime.of(2026, 12, 31, 0, 30)); // UTC로는 12월 30일

        for (String kind : List.of(OTHER, BUG, OPINION)) {
            assertReceived(send(newForm().choose(kind).write(MARK + " " + kind)));

            long id = jdbc.queryForObject("select id from inquiry where content = ?", Long.class, MARK + " " + kind);
            assertThat(operatorAlerts.sent().getLast())
                    .extracting(Alert::type, Alert::content)
                    .containsExactly(
                            AlertType.INQUIRY_RECEIVED, "[깃줍 운영] 새 문의 12/31\n\n문의 %d번, %s".formatted(id, kind));
        }

        assertThat(operatorAlerts.sent()).as("문의 3건의 알림").hasSize(3);
        assertThat(kindsStored()).containsExactly("OTHER", "BUG", "OPINION");
    }

    @Test
    @DisplayName("알림: 보내지 못해도 행이 남고 화면은 같다")
    void failedAlertKeepsTheInquiry(CapturedOutput output) throws Exception {
        String usual = assertReceived(send(newForm().write(MARK + " 알림 성공")));
        operatorAlerts.failAll();

        String failed = assertReceived(send(newForm().write(MARK + " 알림 실패")));

        assertThat(failed).isEqualTo(usual);
        assertThat(contentsStored()).containsExactly(MARK + " 알림 성공", MARK + " 알림 실패");
        assertThat(operatorAlerts.ofType(AlertType.INQUIRY_RECEIVED)).hasSize(2);
        assertThat(output.getAll()).as("앱 로그가 실제로 잡힌다").contains("새 문의 알림 실패: inquiryId=2");
    }

    // ── 내용 확인 ───────────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {"", " \n　\n "})
    @DisplayName("내용 확인: 빈 내용은 저장되지 않고, 안내가 보이고, 고른 종류와 적은 내용이 남는다")
    void emptyContentIsRefused(String blank) throws Exception {
        MvcResult result = send(newForm().choose(OPINION).write(blank));

        assertRefused(result, 400, EMPTY, OPINION, blank);
        assertNothingStored();
    }

    @Test
    @DisplayName("내용 확인: 1,001자는 저장되지 않고, 안내가 보이고, 고른 종류와 적은 내용이 남는다. 줄여서 다시 보내면 저장된다")
    void tooLongContentIsRefused() throws Exception {
        String longText = "\n" + MARK + "\n" + "가".repeat(1_001 - MARK.length() - 1) + " ";
        assertThat(longText.strip()).hasSize(1_001);

        MvcResult result = send(newForm().choose(OTHER).write(longText));

        ContactForm again = assertRefused(result, 400, TOO_LONG, OTHER, longText);
        assertNothingStored();
        assertReceived(send(again.write(MARK + " 줄인 글")));
        assertThat(kindsStored()).as("다시 고르지 않아도 남은 종류").containsExactly("OTHER");
    }

    @Test
    @DisplayName("내용 확인: <script>를 넣어도 글자 그대로 남고 실행되는 요소가 생기지 않는다")
    void scriptStaysText() throws Exception {
        String script = "</textarea><script>alert('" + MARK + "')</script><img src=x onerror=alert(1)>&lt;b&gt;";
        String tooLong = script + "나".repeat(1_001 - script.length());
        Document blank = Jsoup.parse(open("/contact").html());

        ContactForm again = assertRefused(send(newForm().write(tooLong)), 400, TOO_LONG, BUG, tooLong);

        assertThat(again.doc.select("script").eachAttr("src"))
                .as("화면의 스크립트")
                .isEqualTo(blank.select("script").eachAttr("src"));
        assertThat(again.doc.select("script").eachText()).as("인라인 스크립트").allMatch(String::isEmpty);
        assertThat(again.doc.select("[onerror], img[src=x]")).isEmpty();
        assertReceived(send(again.write(script)));
        assertThat(contentsStored()).containsExactly(script);
    }

    // ── 숨은 칸과 같은 문의 ──────────────────────────────────────────

    @Test
    @DisplayName("숨은 칸을 채워 보내면 보낸 뒤 화면이 나오고 행과 알림이 늘지 않는다")
    void filledTrapIsDropped() throws Exception {
        String usual = assertReceived(send(newForm().write(MARK + " 사람")));

        String trapped = assertReceived(send(newForm().write(MARK + " 프로그램").fillTrap("https://spam.example")));

        assertThat(trapped).as("보낸 뒤 화면은 구별되지 않는다").isEqualTo(usual);
        assertThat(contentsStored()).containsExactly(MARK + " 사람");
        assertThat(operatorAlerts.sent()).hasSize(1);
    }

    @Test
    @DisplayName("같은 문의를 10분 안에 다시 보내면 보낸 뒤 화면이 나오고 행과 알림이 늘지 않는다")
    void sameInquiryIsStoredOnce() throws Exception {
        String first = assertReceived(send(newForm().choose(OPINION).write(MARK + " 같은 글")));
        clock.advance(Duration.ofMinutes(9));

        String second = assertReceived(send(newForm().choose(OPINION).write(MARK + " 같은 글")));

        assertThat(second).as("보낸 뒤 화면은 구별되지 않는다").isEqualTo(first);
        assertThat(contentsStored()).containsExactly(MARK + " 같은 글");
        assertThat(operatorAlerts.sent()).hasSize(1);
    }

    // ── 개수 제한 ───────────────────────────────────────────────────

    @Test
    @DisplayName("개수 제한: 10분에 10건 뒤 11번째는 저장되지 않고 안내와 적은 내용이 보인다. 10분이 지나면 다시 저장된다")
    void tenInTenMinutes() throws Exception {
        sendTen(0);
        clock.advance(Duration.ofMinutes(9));

        ContactForm again = assertLimited(newForm().choose(OPINION).write(MARK + " 11번째"), 10);

        clock.advance(Duration.ofMinutes(1));
        assertReceived(send(again));
        assertStoredAndAlerted(11);
        assertThat(contentsStored().getLast()).isEqualTo(MARK + " 11번째");
        assertThat(kindsStored().getLast()).isEqualTo("OPINION");
    }

    @Test
    @DisplayName("개수 제한: KST 하루 100건 뒤 101번째는 저장되지 않고 안내와 적은 내용이 보인다. KST 0시가 지나면 다시 저장된다")
    void hundredInOneKstDay() throws Exception {
        LocalDate day = LocalDate.of(2026, 12, 30);
        clock.set(day.atTime(8, 0)); // 보내는 동안 UTC 날짜가 바뀐다(KST 9시)
        for (int batch = 0; batch < 10; batch++) {
            sendTen(batch * 10);
            clock.advance(Duration.ofMinutes(10));
        }

        ContactForm again = assertLimited(newForm().choose(OTHER).write(MARK + " 101번째"), 100);
        clock.set(day.atTime(23, 59));
        again = assertLimited(again, 100);

        clock.set(day.plusDays(1).atStartOfDay());
        assertReceived(send(again));
        assertStoredAndAlerted(101);
        assertThat(contentsStored().getLast()).isEqualTo(MARK + " 101번째");
        assertThat(kindsStored().getLast()).isEqualTo("OTHER");
    }

    // ── 지우기 ──────────────────────────────────────────────────────

    /** 인수 테스트는 스케줄러를 끄므로 주기 작업 빈이 없다. 같은 작업 클래스를 앱의 서비스로 만들어 부른다. */
    @Test
    @DisplayName("지우기: 1년이 지난 문의는 정리 작업 뒤 없고, 지나지 않은 문의는 남는다")
    void cleanupDeletesAfterOneYear() throws Exception {
        InquiryCleanup cleanup = new InquiryCleanup(inquiries);
        LocalDateTime first = LocalDateTime.of(2027, 1, 4, 9, 0);
        clock.set(first);
        assertReceived(send(newForm().write(MARK + " 먼저")));
        clock.set(first.plusDays(1));
        assertReceived(send(newForm().write(MARK + " 하루 뒤")));

        clock.set(first.plusYears(1).minusHours(1));
        cleanup.cleanup();
        assertThat(contentsStored()).as("1년이 되기 전").hasSize(2);

        clock.set(first.plusYears(1).plusHours(1));
        cleanup.cleanup();
        assertThat(contentsStored()).as("먼저 받은 문의만 1년이 지난 뒤").containsExactly(MARK + " 하루 뒤");
    }

    // ── 처리방침 ────────────────────────────────────────────────────

    @Test
    @DisplayName("처리방침: 문의 페이지의 링크로 열리고, 수집 항목·이용 목적·보관 기간·파기·국외 이전에 문의 페이지 내용이 있다")
    void privacyPolicyCoversTheContactPage() throws Exception {
        List<String> links = newForm().form.select("a:matchesOwn(^개인정보 처리방침$)").eachAttr("href");
        assertThat(links).containsExactly("/privacy");

        Document privacy = Jsoup.parse(open(links.getFirst()).html());

        assertThat(lines(privacy, "수집 항목")).contains("문의 페이지로 보낼 때: 문의 종류, 내용, 받은 시각(이메일 주소는 받지 않아요)");
        assertThat(lines(privacy, "이용 목적")).contains("문의 페이지: 보내 주신 의견으로 서비스 개선");
        assertThat(lines(privacy, "보관 기간")).contains("문의 페이지로 받은 내용은 받은 날부터 1년 보관한 뒤 삭제해요.");
        assertThat(lines(privacy, "파기 절차와 방법")).contains("문의 페이지로 받은 내용도 앱이 데이터베이스에서 자동으로 지우고, 로그에 남기지 않아요.");
        assertThat(section(privacy, "국외 이전")
                        .select("h3:matchesOwn(^웹사이트에 접속하거나 문의할 때$) + ul > li")
                        .eachText())
                .as("국외 이전의 Cloudflare")
                .contains(
                        "이전받는 자: Cloudflare, Inc., dpo@cloudflare.com",
                        "이전되는 항목: IP 주소, 브라우저 정보, 구독 폼에 적은 이메일 주소, 문의 페이지에 적은 내용, 문의 메일의 주소와 내용",
                        "이전 시기와 방법: 웹사이트에 접속하거나 문의 페이지·문의 메일로 보낼 때 네트워크로 전송",
                        "거부 방법과 효과: 웹사이트에 접속하지 않으면 돼요. 거부하면 웹사이트, 구독, 문의 페이지를 이용할 수 없어요.");
    }

    @Test
    @DisplayName("처리방침: 시행일은 yyyy년 M월 d일 형식의 있는 날짜다")
    void effectiveDateIsARealDate() throws Exception {
        String date = section(Jsoup.parse(open("/privacy").html()), "시행일")
                .select(".policy-item__body")
                .text();

        DateTimeFormatter format =
                DateTimeFormatter.ofPattern("uuuu년 M월 d일", Locale.KOREAN).withResolverStyle(ResolverStyle.STRICT);
        assertThat(LocalDate.parse(date, format).format(format)).isEqualTo(date);
    }

    // ── 도우미 ──────────────────────────────────────────────────────

    /** 화면에 그려진 문의 폼. 사람이 보는 글자(라벨)로 칸을 찾아 채우고, 보낼 이름과 값은 폼에서 읽는다. */
    private static final class ContactForm {

        private final Document doc;
        private final FormElement form;
        private final Element textarea;
        private String content;

        ContactForm(Page page) {
            doc = Jsoup.parse(page.html());
            form = doc.expectForm("main form");
            textarea = form.expectFirst(
                    "#" + form.expectFirst("label:matchesOwn(^내용$)").attr("for"));
            content = shownContent(page.html());
        }

        /** 브라우저처럼 줄바꿈을 {@code \n}으로 맞추고, 여는 태그 바로 뒤 줄바꿈 하나를 버린다. */
        private static String shownContent(String html) {
            int open = html.indexOf('>', html.indexOf("<textarea")) + 1;
            String raw = html.substring(open, html.indexOf("</textarea>", open)).replace("\r\n", "\n");
            return Parser.unescapeEntities(raw.startsWith("\n") ? raw.substring(1) : raw, false);
        }

        List<String> kinds() {
            return form.select("fieldset label").eachText();
        }

        List<String> chosen() {
            return form.select("fieldset label:has(input[type=radio][checked])").eachText();
        }

        String content() {
            return content;
        }

        List<String> errors() {
            return form.select(".field__error").eachText();
        }

        ContactForm choose(String kind) {
            form.select("input[type=radio]").removeAttr("checked");
            form.expectFirst("fieldset label:contains(" + kind + ") input[type=radio]")
                    .attr("checked", true);
            return this;
        }

        ContactForm write(String text) {
            content = text;
            return this;
        }

        ContactForm fillTrap(String value) {
            form.expectFirst("[aria-hidden=true] input").val(value);
            return this;
        }

        MockHttpServletRequestBuilder request() {
            assertThat(form.attr("method")).isEqualTo("post");
            MockHttpServletRequestBuilder request = post(form.attr("action"));
            for (KeyVal field : form.formData()) {
                boolean typed = field.key().equals(textarea.attr("name"));
                request.param(field.key(), typed ? content.replace("\n", "\r\n") : field.value());
            }
            return request;
        }
    }

    private ContactForm newForm() throws Exception {
        return new ContactForm(open("/contact"));
    }

    private MvcResult send(ContactForm form) throws Exception {
        return mvc.perform(form.request()).andReturn();
    }

    /** 서로 다른 문의 10건을 같은 시각에 보낸다. */
    private void sendTen(int from) throws Exception {
        for (int i = 1; i <= 10; i++) {
            assertReceived(send(newForm().write(MARK + " " + (from + i) + "번째 글")));
        }
    }

    /** 보낸 뒤 화면으로 가고 {@code 잘 받았어요}가 보인다. 그 화면의 HTML을 돌려준다. */
    private String assertReceived(MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus()).as("보낸 응답").isEqualTo(303);
        assertThat(result.getResponse().getHeader("Location")).isEqualTo("/contact/sent");
        Page sent = open("/contact/sent");
        assertThat(sent.status()).isEqualTo(200);
        assertThat(Jsoup.parse(sent.html()).select("main h1").eachText()).containsExactly("잘 받았어요");
        return sent.html();
    }

    /** 문의 화면이 다시 나오고 안내 하나, 고른 종류, 적은 내용이 있다. */
    private static ContactForm assertRefused(MvcResult result, int status, String error, String kind, String content)
            throws Exception {
        Page page = Page.of(result);
        assertThat(page.status()).isEqualTo(status);
        assertThat(page.view()).isEqualTo("pages/contact");
        ContactForm form = new ContactForm(page);
        assertThat(form.errors()).as("안내").containsExactly(error);
        assertThat(form.chosen()).as("고른 종류").containsExactly(kind);
        assertThat(form.content()).as("적은 내용").isEqualTo(content);
        return form;
    }

    private ContactForm assertLimited(ContactForm form, int stored) throws Exception {
        ContactForm again = assertRefused(send(form), 429, LIMIT, form.chosen().getFirst(), form.content());
        assertStoredAndAlerted(stored);
        return again;
    }

    private void assertNothingStored() {
        assertStoredAndAlerted(0);
    }

    private void assertStoredAndAlerted(int count) {
        assertThat(contentsStored()).as("저장된 문의").hasSize(count);
        assertThat(operatorAlerts.sent()).as("알림").hasSize(count);
    }

    private List<String> contentsStored() {
        return jdbc.queryForList("select content from inquiry order by id", String.class);
    }

    private List<String> kindsStored() {
        return jdbc.queryForList("select kind from inquiry order by id", String.class);
    }

    private static List<String> lines(Document privacy, String title) {
        return section(privacy, title).select(".policy-item__body li").eachText();
    }

    private static Element section(Document privacy, String title) {
        List<Element> found = privacy.select(".policy-item").stream()
                .filter(item -> item.select("h2").text().equals(title))
                .toList();
        assertThat(found).as("처리방침의 %s", title).hasSize(1);
        return found.getFirst();
    }
}
