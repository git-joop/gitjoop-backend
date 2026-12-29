package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.core.subscription.Subscriber;
import jakarta.servlet.RequestDispatcher;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

/**
 * 개인정보 처리방침 인수 테스트 (TE-007): F-030 처리방침 페이지 내용(planning/02 §5.1)과,
 * 모든 화면(W1~W12, 404·500) 꼬리말·구독 페이지의 처리방침 링크.
 *
 * <p>MockMvc는 서블릿 컨테이너의 오류 디스패치를 하지 않으므로, 404(어느 경로에도 맞지 않는 주소)·500 화면은
 * 컨테이너가 하는 것처럼 오류 경로({@code /error})에 상태 코드 속성을 넣어 연다.
 */
class PrivacyLinkAcceptanceTest extends WebAcceptanceSupport {

    private static final String PRIVACY_LINK = "href=\"/privacy\"";
    private static final LocalDate DAY = LocalDate.of(2026, 11, 24);

    @Test
    void F030_처리방침_페이지가_있고_내용은_planning_02_5_1을_따른다() throws Exception {
        Page page = open("/privacy");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.view()).isEqualTo("pages/privacy");
        String main = page.main();
        assertThat(main).contains("<h1>개인정보 처리방침</h1>");
        Document doc = Jsoup.parse(page.html());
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
        assertThat(main)
                .contains(
                        "이메일 주소, 수집·이용 동의 일시",
                        "인증 메일, 환영 메일, 정기 메일",
                        "수신 거부하면 바로 삭제해요",
                        "24시간 안에 인증하지 않은 신청은 삭제해요",
                        "일시 반송이 3일 연속이면 삭제해요",
                        "미국",
                        "제3자에게 제공하지 않아요",
                        "수신 거부");
        assertThat(item(doc, "수집 항목")).contains("구독하는 동안 생기는 구독·발송 기록: 구독 상태와 시각, 인증·정기 메일 발송 기록, 반송 횟수");
        assertThat(item(doc, "수집 항목")).contains("문의 페이지로 보낼 때: 문의 종류, 내용, 받은 시각(이메일 주소는 받지 않아요)");
        assertThat(item(doc, "이용 목적")).contains("문의 메일: 답변", "문의 페이지: 보내 주신 의견으로 서비스 개선");
        assertThat(item(doc, "보관 기간")).contains("3개월 안에 삭제해요", "문의 페이지로 받은 내용은 받은 날부터 1년 보관한 뒤 삭제해요.");
        assertThat(item(doc, "파기 절차와 방법"))
                .contains("되살릴 수 없게 지워요", "구독·발송 기록까지 앱이 데이터베이스에서 자동으로", "이메일 주소를 로그에 남기지 않아요", "메일함과 휴지통에서");
        assertThat(item(doc, "처리 위탁"))
                .contains("메일 발송: Resend(Plus Five Five, Inc.)", "Cloudflare, Inc.", "Google LLC(Gmail)");
        assertThat(item(doc, "국외 이전")).contains("개인정보 보호법 제28조의8 제1항 제3호", "문의 페이지에 적은 내용");
        assertThat(doc.select("#transfer h3 + ul > li:first-child").eachText())
                .as("국외 이전의 받는 곳")
                .containsExactly(
                        "이전받는 자: Resend(Plus Five Five, Inc.), privacy@resend.com",
                        "이전받는 자: Cloudflare, Inc., dpo@cloudflare.com",
                        "이전받는 자: Google LLC, googlekrsupport@google.com");
        assertThat(doc.select("#transfer h3 + ul"))
                .hasSize(3)
                .allSatisfy(list -> assertThat(list.select("> li").eachText())
                        .extracting(line -> line.substring(0, line.indexOf(": ")))
                        .containsExactly("이전받는 자", "이전되는 국가", "이전되는 항목", "이전 목적", "이전 시기와 방법", "보관 기간", "거부 방법과 효과"));
        assertThat(item(doc, "안전성 확보 조치")).contains("데이터베이스와 관리 페이지는 인터넷에 공개하지 않아요");
        assertThat(item(doc, "만 14세 미만")).contains("구독할 수 없어요");
        assertThat(item(doc, "자동 수집")).contains("쓰지 않아요", "재지 않아요", "IP 주소와 브라우저 정보");
        assertThat(item(doc, "개인정보 보호책임자")).contains("깃줍 개인정보 담당");
        assertThat(item(doc, "피해 구제")).contains("1833-6972", "118", "182");
        assertThat(item(doc, "시행일")).matches("\\d{4}년 \\d{1,2}월 \\d{1,2}일");
        assertThat(doc.select("main a, main table")).as("주소는 글자이고 표가 없다").isEmpty();
        assertThat(main).doesNotContain("Resend, Inc.");
        assertThat(main).doesNotContain("매일" + " 메일"); // 옛 용어가 없다 (BE-017, gitjoop-docs#78. 나눠 쓴 것은 git grep 0건 기준 때문)
    }

    @Test
    void F030_구독_페이지에서_처리방침으로_연결된다() throws Exception {
        Page w2 = open("/subscribe");
        Page w1 = open("/");

        // 꼬리말과 별도로 폼의 동의 영역에도 링크가 있다
        assertThat(formOf(w2)).contains(PRIVACY_LINK, "개인정보 처리방침 전체 보기");
        assertThat(formOf(w1)).contains(PRIVACY_LINK);
    }

    @Test
    void F030_모든_화면의_꼬리말에_처리방침_링크가_있다() throws Exception {
        // W1(메일 없음)을 먼저 연다
        Map<String, Page> screens = new LinkedHashMap<>();
        screens.put("W1 첫 화면 (발송된 메일 없음)", open("/"));
        screens.put("W8 아카이브 목록 (빈 상태)", open("/archive/dates"));

        publishedDay(DAY, true, 4);
        Subscriber subscriber = data.activeSubscriber("active@example.test");
        String verifyToken = subscribeAndGetToken("new@example.test");

        screens.put("W1 첫 화면", open("/"));
        screens.put("W2 구독 페이지", open("/subscribe"));
        screens.put("W2 구독 페이지 (오류)", postSubscribe("not-an-email", false));
        screens.put("W3 신청 결과 안내", open("/subscribe/sent"));
        screens.put("W4a 구독 확인", perform(get("/subscribe/verify").param("token", verifyToken)));
        screens.put("W4 인증 완료", perform(post("/subscribe/verify").param("token", verifyToken)));
        screens.put("W5 인증 만료·무효", perform(get("/subscribe/verify").param("token", "unknown")));
        screens.put("W6 수신 거부 확인", perform(get("/unsubscribe").param("token", subscriber.getUnsubscribeToken())));
        screens.put("W7 수신 거부 완료", open("/unsubscribe/done"));
        screens.put("W8 아카이브 목록", open("/archive/dates"));
        screens.put("W9 아카이브 날짜별 상세", open("/archive/" + DAY));
        screens.put("W10 레포 상세", open("/repos/" + repoOf(1)));
        screens.put("W11 개인정보 처리방침", open("/privacy"));
        screens.put("W12 없는 날짜", open("/archive/2020-01-01"));
        screens.put("W12 없는 레포", open("/repos/nobody/nothing"));
        screens.put(
                "404 어느 경로에도 맞지 않는 주소",
                perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/no/such/page")));
        screens.put("405 (그 밖의 4xx)", perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 405)));
        screens.put(
                "500 서버 오류",
                perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)
                        .requestAttr(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("boom"))));

        Map<String, String> expectedViews = Map.ofEntries(
                Map.entry("W1 첫 화면 (발송된 메일 없음)", "pages/home"),
                Map.entry("W8 아카이브 목록 (빈 상태)", "pages/archive-list"),
                Map.entry("W1 첫 화면", "pages/home"),
                Map.entry("W2 구독 페이지", "pages/subscribe"),
                Map.entry("W2 구독 페이지 (오류)", "pages/subscribe"),
                Map.entry("W3 신청 결과 안내", "pages/subscribe-sent"),
                Map.entry("W4a 구독 확인", "pages/verify"),
                Map.entry("W4 인증 완료", "pages/verify-done"),
                Map.entry("W5 인증 만료·무효", "pages/verify-expired"),
                Map.entry("W6 수신 거부 확인", "pages/unsubscribe"),
                Map.entry("W7 수신 거부 완료", "pages/unsubscribe-done"),
                Map.entry("W8 아카이브 목록", "pages/archive-list"),
                Map.entry("W9 아카이브 날짜별 상세", "pages/archive-detail"),
                Map.entry("W10 레포 상세", "pages/repo"),
                Map.entry("W11 개인정보 처리방침", "pages/privacy"),
                Map.entry("W12 없는 날짜", "error/404"),
                Map.entry("W12 없는 레포", "error/404"),
                Map.entry("404 어느 경로에도 맞지 않는 주소", "error/404"),
                Map.entry("405 (그 밖의 4xx)", "error/404"),
                Map.entry("500 서버 오류", "error/500"));
        Map<String, Integer> expectedStatus = Map.of(
                "W2 구독 페이지 (오류)", 400,
                "W12 없는 날짜", 404,
                "W12 없는 레포", 404,
                "404 어느 경로에도 맞지 않는 주소", 404,
                "405 (그 밖의 4xx)", 405,
                "500 서버 오류", 500);

        screens.forEach((name, page) -> {
            assertThat(page.view()).as("%s 화면", name).isEqualTo(expectedViews.get(name));
            assertThat(page.status()).as("%s 상태 코드", name).isEqualTo(expectedStatus.getOrDefault(name, 200));
            assertThat(page.footer()).as("%s 꼬리말", name).contains(PRIVACY_LINK, "개인정보 처리방침");
        });
        assertThat(screens.get("500 서버 오류").main()).contains("잠시 문제가 생겼어요");
        assertThat(screens.get("404 어느 경로에도 맞지 않는 주소").main()).contains("주울 게 없는 곳이에요");
    }

    @Test
    void 어느_경로에도_맞지_않는_주소는_404다() throws Exception {
        Page page = open("/no/such/page");

        assertThat(page.status()).isEqualTo(404);
    }

    // ── 도우미 ──────────────────────────────────────────────────────

    /** 제목이 {@code title}인 항목 하나의 내용 글자. */
    private static String item(Document doc, String title) {
        List<String> bodies = doc.select(".policy-item").stream()
                .filter(item -> item.select("h2").text().equals(title))
                .map(item -> item.select(".policy-item__body").text())
                .toList();
        assertThat(bodies).as("처리방침의 %s", title).hasSize(1);
        return bodies.getFirst();
    }

    private static String formOf(Page page) {
        int start = page.html().indexOf("<form class=\"subscribe-form\"");
        assertThat(start).as("구독 폼").isGreaterThanOrEqualTo(0);
        return page.html().substring(start, page.html().indexOf("</form>", start));
    }
}
