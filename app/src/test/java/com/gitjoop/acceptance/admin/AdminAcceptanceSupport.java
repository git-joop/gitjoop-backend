package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MvcHelpers;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 관리 페이지 인수 테스트(TE-012) 공용 도우미.
 *
 * <p>요청은 {@code MockMvc}로 앱 전체(접속 필터·관리 컨트롤러·조회 서비스·실행 서비스·Thymeleaf·DB)에 보낸다. 실제 서버가
 * 없으므로 관리 포트는 설정값({@code gitjoop.admin.port}, 기본 9090)이고, 요청은 {@code AcceptanceTest}의 관리 포트 요청
 * 도우미(TE-020)로 만든다: 받은 포트를 그 값으로 두고 {@code Host: localhost:{관리 포트}}를 넣고(없으면 403, gitjoop-docs#108),
 * POST에는 같은 {@code Origin}을 넣는다.
 *
 * <p>관리 배치 실행은 동기 실행기({@code AdminBatchExecutor.sync()}, {@code FakeExternalConfiguration})로 요청 스레드에서
 * 끝까지 돈다. 그래서 {@code POST /admin/batch} 응답이 온 뒤에 그날 결과를 바로 확인한다(폴링 대기 없음).
 *
 * <p>인수 테스트 앱은 프로필이 없으므로 실행 환경은 운영이고, 미리보기 모드는 기본값(켜짐)이다.
 * 시계는 2026-11-25(수) 05:00 KST에서 시작한다.
 */
abstract class AdminAcceptanceSupport extends AcceptanceTest {

    static final String OPERATOR = TestGitjoopProperties.OPERATOR_ADDRESS_VALUE;
    static final String SITE_SUBJECT_PREFIX = "[깃줍] ";
    static final String FIRST_HOOK = "1위 레포를 한 줄로 설명하는 hook";
    static final String OTHER_HOOK = "다른 레포의 hook";

    // ── 요청 ─────────────────────────────────────────────────

    /** 관리 화면 응답: 상태 코드, 뷰 이름(없으면 null), 모델, 본문, 이동 주소. */
    record Page(int status, String view, Map<String, Object> model, String html, String location) {

        static Page of(MvcResult result) throws Exception {
            var mav = result.getModelAndView();
            return new Page(
                    result.getResponse().getStatus(),
                    MvcHelpers.viewName(result),
                    mav == null ? Map.of() : mav.getModel(),
                    result.getResponse().getContentAsString(StandardCharsets.UTF_8),
                    result.getResponse().getHeader(HttpHeaders.LOCATION));
        }

        <T> T model(String name, Class<T> type) {
            return type.cast(model.get(name));
        }

        Document document() {
            return Jsoup.parse(html);
        }
    }

    /** 관리 포트·{@code Host: localhost}로 GET. */
    Page adminGet(String path) throws Exception {
        return Page.of(getOnAdminPort(path));
    }

    /** 관리 포트·{@code Host: localhost}·같은 {@code Origin}으로 폼 POST. {@code params}는 이름, 값 순서. */
    Page adminPost(String path, String... params) throws Exception {
        return Page.of(postOnAdminPort(path, params));
    }

    Page adminPostWithOrigin(String path, String origin, String... params) throws Exception {
        return Page.of(postOnAdminPortWithOrigin(path, origin, params));
    }

    /** 관리 화면의 배치 실행 버튼(POST /admin/batch). 미리보기 모드라 확인 없이 303이다. */
    Page runBatch(LocalDate date) throws Exception {
        Page page = adminPost("/admin/batch", "date", date.toString());
        assertThat(page.status()).as("배치 실행 POST는 303").isEqualTo(303);
        return page;
    }

    /** 303 이동 주소를 따라 GET (관리 화면 안의 이동). */
    Page follow(Page redirect) throws Exception {
        assertThat(redirect.status()).isEqualTo(303);
        String location = redirect.location();
        int hash = location.indexOf('#');
        return adminGet(hash < 0 ? location : location.substring(0, hash));
    }

    // ── 준비 ─────────────────────────────────────────────────

    /**
     * 정상 하루: Trending 25개, 탑10 레포의 GitHub 응답, 스키마에 맞는 AI 응답(1위만 {@link #FIRST_HOOK}).
     * 그래서 탑10 10개가 모두 전체 소개가 된다.
     */
    void givenNormalDay() {
        givenDay(TrendingFixtures.normal());
    }

    /** {@link #givenNormalDay()}와 같되 Trending 목록을 정한다. AI 응답의 {@link #FIRST_HOOK}은 {@link #repoOf}(1)에만 간다. */
    void givenDay(List<TrendingItem> items) {
        trending.respondWith(items);
        items.stream().filter(i -> i.rank() <= 10).forEach(i -> github.givenRepo(i.fullName()));
        llm.forPrompt(promptKey(repoOf(1)), Behavior.success(analysis(FIRST_HOOK)));
        llm.defaultBehavior(Behavior.success(analysis(OTHER_HOOK)));
    }

    /** 사용자 프롬프트에서 그 레포를 가리키는 줄 (AI 분석 입력의 "- 이름: owner/name"). */
    static String promptKey(String fullName) {
        return "- 이름: " + fullName + "\n";
    }

    static String repoOf(int rank) {
        return TrendingFixtures.item(rank).fullName();
    }

    static String analysis(String hook) {
        return """
                {"hook":"%s","oneLiner":"한 줄 소개","easyExplanation":"쉬운 설명","reason":"지금 뜨는 이유",\
                "detail":{"overview":["자세한 설명"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""".formatted(hook);
    }

    // ── 확인 ─────────────────────────────────────────────────

    String status(LocalDate date) {
        List<String> statuses =
                jdbc.queryForList("select status from daily_run where run_date = ?", String.class, date);
        return statuses.isEmpty() ? null : statuses.getFirst();
    }

    long runRows(LocalDate date) {
        return count("select count(*) from daily_run where run_date = ?", date);
    }

    long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    /** 정기 메일(미리보기 포함). 운영자 알림·인증 메일은 빼고. */
    List<SentMail> dailyMails() {
        return mailSender.sent().stream()
                .filter(m -> m.mail().subject().startsWith(SITE_SUBJECT_PREFIX))
                .toList();
    }

    List<SentMail> dailyMailsTo(String email) {
        return dailyMails().stream().filter(m -> m.mail().to().equals(email)).toList();
    }
}
