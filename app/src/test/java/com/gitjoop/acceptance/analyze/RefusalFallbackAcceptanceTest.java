package com.gitjoop.acceptance.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * TE-029: 하루 배치에서 AI가 거절하면 다시 요청 모델(Claude Opus 4.8)로 1번 더 부른다 (DEC-45, F-024, F-032, F-036,
 * 01-backend-setup.md §5.1 "거절 시 다른 모델로 1번 더", 02-architecture.md §4.2·§6.5).
 *
 * <p>하루는 관리 페이지 배치 실행({@code POST /admin/batch}, 동기 실행기)으로 수집부터 발송까지 돌린다. 인수 테스트 앱은 미리보기
 * 모드라 메일은 운영자 주소로 1통 간다. 결과는 렌더링된 W9({@code /archive/{date}})·메일 HTML·A2({@code /admin/runs/{date}})로
 * 본다. 가짜 AI는 요청의 모델 선택({@code MAIN}·{@code FALLBACK})마다 다른 응답을 준다.
 *
 * <p>설정 단가(application.yml): 주 모델 $4/$20, 다시 요청 모델 $5/$25 (100만 토큰당 입력/출력), 하루 한도 $5.
 */
class RefusalFallbackAcceptanceTest extends AcceptanceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 24);
    private static final String MAIN = "claude-opus-5-5";
    private static final String FALLBACK = "claude-opus-4-8";
    private static final String EXPLANATION = "사이버 보안 분류기가 이 요청을 막았어요";
    private static final String OTHER_HOOK = "다른 레포의 제목";
    private static final String FALLBACK_HOOK = "다시 요청 모델이 쓴 제목";
    private static final String FALLBACK_ONE_LINER = "다시 요청 모델이 쓴 한 줄 소개예요.";
    private static final String FALLBACK_EASY = "다시 요청 모델이 쓴 쉬운 설명이에요.";
    private static final String SHORT_NOTICE = "오늘은 소개 글을 준비하지 못해 순위만 알려 드려요.";

    // ── 준비·실행 ─────────────────────────────────────────────

    private static String repoOf(int rank) {
        return TrendingFixtures.item(rank).fullName();
    }

    /** AI 분석 사용자 프롬프트에서 그 레포를 정확히 가리키는 줄. */
    private static String promptKey(int rank) {
        return "- 이름: " + repoOf(rank) + "\n";
    }

    private static String analysis(String hook, String oneLiner, String easy) {
        return """
                {"hook":"%s","oneLiner":"%s","easyExplanation":"%s","reason":null,"detail":{"overview":["자세한 설명"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""".formatted(hook, oneLiner, easy);
    }

    /** 다시 요청 모델의 정상 응답 (입력 1000·출력 500 토큰). */
    private static Behavior fallbackAnswer() {
        return Behavior.success(analysis(FALLBACK_HOOK, FALLBACK_ONE_LINER, FALLBACK_EASY));
    }

    /** 정상 하루: Trending 25개, 탑10 GitHub 응답, 그 밖의 레포는 스키마에 맞는 AI 응답(입력 1000·출력 500 토큰). */
    private void givenNormalDay() {
        trending.respondWith(TrendingFixtures.normal());
        TrendingFixtures.normal().stream().filter(i -> i.rank() <= 10).forEach(i -> github.givenRepo(i.fullName()));
        llm.defaultBehavior(Behavior.success(analysis(OTHER_HOOK, "다른 레포 한 줄", "다른 레포 쉬운 설명")));
    }

    /** 관리 페이지 배치 실행으로 그날을 발송까지 돌린다. */
    private void runDay() throws Exception {
        MvcResult result = postOnAdminPort("/admin/batch", "date", DAY.toString());
        assertThat(result.getResponse().getStatus()).as("배치 실행 POST").isEqualTo(303);
        assertThat(jdbc.queryForObject("select status from daily_run where run_date = ?", String.class, DAY))
                .isEqualTo("SENT");
    }

    private List<LlmRequest> requestsFor(int rank) {
        return llm.requests().stream()
                .filter(r -> r.userPrompt().contains(promptKey(rank)))
                .toList();
    }

    private Map<String, Object> introduction(int rank) {
        return jdbc.queryForMap("""
                select i.volume, i.short_reason, i.analysis_status, i.hook, i.cost_usd, i.ai_model,
                       i.refusal_model, i.refusal_category, i.refusal_explanation, i.ai_failure_reason
                from introduction i join repository r on r.id = i.repo_id
                where r.full_name = ?
                """, repoOf(rank));
    }

    private BigDecimal dayCost() {
        return jdbc.queryForObject(
                "select sum(i.cost_usd) from introduction i join daily_run d on d.id = i.run_id where d.run_date = ?",
                BigDecimal.class,
                DAY);
    }

    // ── 화면 ─────────────────────────────────────────────────

    /** W9 그날 화면의 그 레포 항목. */
    private Element w9Item(int rank) throws Exception {
        MvcResult result = mvc.perform(
                        MockMvcRequestBuilders.get("/archive/" + DAY).header(HttpHeaders.HOST, "localhost"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        Document day = Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        Element item = day.getElementById(repoOf(rank).replace("/", "--"));
        assertThat(item).as("W9 %s 항목", repoOf(rank)).isNotNull();
        return item;
    }

    /** 그날 운영자에게 간 미리보기 메일 HTML. */
    private String previewMailHtml() {
        List<SentMail> mails = mailSender.sentTo(TestGitjoopProperties.OPERATOR_ADDRESS_VALUE).stream()
                .filter(m -> m.mail().subject().startsWith("[깃줍] "))
                .toList();
        assertThat(mails).as("미리보기 메일 1통").hasSize(1);
        return mails.getFirst().mail().html();
    }

    private Document a2() throws Exception {
        MvcResult result = getOnAdminPort("/admin/runs/" + DAY);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** A2 레포 표의 그 레포 행. */
    private static Element a2Row(Document a2, int rank) {
        Element row = a2.selectFirst("tr.repo[id=" + repoOf(rank).replace("/", "--") + "]");
        assertThat(row).as("A2 %s 행", repoOf(rank)).isNotNull();
        return row;
    }

    /** A2 행의 칸 글자: 0 순위, 1 레포, 2 구분, 3 분량, 4 부르지 않은 이유, 5 짧은 소개 사유, 6 AI 모델, 7 비용. */
    private static String a2Cell(Element row, int index) {
        return row.select("> td").get(index).text();
    }

    /** A2 행 아래 접는 영역({@code <details>}). */
    private static Element a2Details(Element row) {
        Element detail = row.nextElementSibling();
        assertThat(detail).isNotNull();
        assertThat(detail.hasClass("repo-detail")).isTrue();
        Element details = detail.selectFirst("details");
        assertThat(details).isNotNull();
        return details;
    }

    /** A2 접는 영역의 거절 줄({@code <pre>}가 아닌 {@code <p>}). 없으면 null. */
    private static String a2Refusal(Element row) {
        Element p = a2Details(row).selectFirst("> p");
        return p == null ? null : p.text();
    }

    /** A2 접는 영역의 AI 실패 이유. 없으면 null. */
    private static String a2FailureReason(Element row) {
        Element h3 = a2Details(row).selectFirst("h3:containsOwn(AI 실패 이유)");
        return h3 == null ? null : h3.nextElementSibling().text();
    }

    /** A2 위쪽 요약 표의 그날 AI 비용 칸 글자 (A1과 같은 요약 칸). */
    private static List<String> a2SummaryTexts(Document a2) {
        return a2.select("table.summary tbody td").eachText();
    }

    // ── 수용 기준 ─────────────────────────────────────────────

    @Test
    @DisplayName("주 모델이 cyber로 거절(출력 0)하고 다시 요청이 성공하면 W9·메일에 전체 소개, A2에 다시 요청 모델과 거절 줄, 그날 비용에 거절 비용 없음")
    void cyberRefusalThenFallbackSuccessIsFullIntro() throws Exception {
        givenNormalDay();
        // 거절 응답: 입력 50만 토큰. 청구된다면 $2.00이 더해진다
        llm.forPrompt(promptKey(1), Behavior.refusal("cyber", EXPLANATION).withTokens(500_000, 0), fallbackAnswer());

        runDay();

        List<LlmRequest> requests = requestsFor(1);
        assertThat(requests)
                .extracting(LlmRequest::model)
                .containsExactly(LlmRequest.Model.MAIN, LlmRequest.Model.FALLBACK);
        assertThat(requests.get(1)).as("모델만 다른 같은 요청").isEqualTo(requests.get(0).toFallback());
        assertThat(llm.requests().stream().filter(r -> r.model() == LlmRequest.Model.FALLBACK))
                .as("다시 요청은 거절된 레포만")
                .hasSize(1);

        Element item = w9Item(1);
        assertThat(item.text()).contains(FALLBACK_HOOK).doesNotContain(SHORT_NOTICE);
        assertThat(item.select(".intro-easy p").eachText())
                .as("W9 쉬운 설명(전체 소개)")
                .containsExactly(FALLBACK_EASY);
        assertThat(previewMailHtml()).as("메일에 전체 소개").contains(FALLBACK_HOOK, FALLBACK_ONE_LINER);

        Element row = a2Row(a2(), 1);
        assertThat(a2Cell(row, 3)).isEqualTo("전체 소개");
        assertThat(a2Cell(row, 6)).as("A2 AI 모델").isEqualTo(FALLBACK);
        assertThat(a2Refusal(row)).as("A2 거절 줄").isEqualTo(MAIN + " 거절 · cyber · " + EXPLANATION);
        assertThat(a2FailureReason(row)).isNull();
        assertThat(a2Cell(row, 7))
                .as("거절 $0 + 다시 요청 1000·500 × $5/$25 = $0.0175")
                .isEqualTo("$0.02");

        // 9개 레포 × (1000 × $4 + 500 × $20)/M = $0.126, 다시 요청 $0.0175. 거절(50만 토큰)은 청구되지 않음
        BigDecimal expected = new BigDecimal("0.1435");
        assertThat(dayCost()).as("그날 AI 비용").isEqualByComparingTo(expected);
        assertThat(a2SummaryTexts(a2())).as("A2 요약의 그날 AI 비용").contains("$0.14");
        assertThat(introduction(1))
                .containsEntry("ai_model", FALLBACK)
                .containsEntry("refusal_model", MAIN)
                .containsEntry("refusal_category", "cyber")
                .containsEntry("refusal_explanation", EXPLANATION);
    }

    @Test
    @DisplayName("두 모델이 모두 거절하면 짧은 소개(AI 실패)이고 A2 실패 이유가 '{주 모델} 거절(cyber) 뒤 {다시 요청 모델}: 거절(…)'이다")
    void bothRefuseIsShortIntro() throws Exception {
        givenNormalDay();
        llm.forPrompt(
                promptKey(2),
                Behavior.refusal("cyber", EXPLANATION),
                Behavior.refusal(null, null).withTokens(1_500, 0));

        runDay();

        assertThat(requestsFor(2))
                .extracting(LlmRequest::model)
                .containsExactly(LlmRequest.Model.MAIN, LlmRequest.Model.FALLBACK);
        assertThat(introduction(2)).containsEntry("volume", "SHORT").containsEntry("short_reason", "AI_FAILED");

        Element item = w9Item(2);
        assertThat(item.text()).as("W9 짧은 소개").contains(SHORT_NOTICE);
        assertThat(item.select(".intro-easy")).isEmpty();

        Element row = a2Row(a2(), 2);
        assertThat(a2Cell(row, 3)).isEqualTo("짧은 소개");
        assertThat(a2Cell(row, 5)).startsWith("AI 실패");
        assertThat(a2FailureReason(row)).as("A2 AI 실패 이유").isEqualTo(MAIN + " 거절(cyber) 뒤 " + FALLBACK + ": 거절(분류 없음)");
        assertThat(a2Refusal(row)).as("거절 줄은 주 모델의 거절").isEqualTo(MAIN + " 거절 · cyber · " + EXPLANATION);
        assertThat(a2Cell(row, 6)).isEqualTo(FALLBACK);
    }

    @Test
    @DisplayName("거절이 아닌 실패(읽을 수 없는 응답)는 다시 요청하지 않는다: AI 호출 1번, 짧은 소개")
    void unreadableIsNotRetried() throws Exception {
        givenNormalDay();
        llm.forPrompt(promptKey(3), Behavior.success("오늘의 레포는 멋져요"), fallbackAnswer());

        runDay();

        assertThat(requestsFor(3)).as("AI 호출 1번").extracting(LlmRequest::model).containsExactly(LlmRequest.Model.MAIN);
        assertThat(llm.requests()).noneMatch(r -> r.model() == LlmRequest.Model.FALLBACK);
        assertThat(introduction(3))
                .containsEntry("volume", "SHORT")
                .containsEntry("short_reason", "AI_FAILED")
                .containsEntry("ai_model", MAIN)
                .containsEntry("refusal_model", null);
        assertThat(w9Item(3).text()).contains(SHORT_NOTICE).doesNotContain(FALLBACK_HOOK);

        Element row = a2Row(a2(), 3);
        assertThat(a2FailureReason(row)).startsWith("응답을 읽을 수 없음: JSON이 아님");
        assertThat(a2Refusal(row)).as("거절 줄 없음").isNull();
    }

    @Test
    @DisplayName("첫 거절(bio, 청구됨) 비용으로 하루 한도를 넘으면 다시 요청하지 않고 비용 한도 짧은 소개가 된다")
    void refusalCostOverLimitIsNotRetried() throws Exception {
        givenNormalDay();
        // bio 거절은 청구된다: 130만 토큰 × $4/M = $5.2 > $5
        llm.forPrompt(promptKey(1), Behavior.refusal("bio", EXPLANATION).withTokens(1_300_000, 0), fallbackAnswer());

        runDay();

        assertThat(requestsFor(1)).as("다시 요청 없음").extracting(LlmRequest::model).containsExactly(LlmRequest.Model.MAIN);
        assertThat(llm.requests()).noneMatch(r -> r.model() == LlmRequest.Model.FALLBACK);
        Map<String, Object> intro = introduction(1);
        assertThat(intro)
                .containsEntry("volume", "SHORT")
                .containsEntry("short_reason", "COST_LIMIT")
                .containsEntry("analysis_status", "COST_LIMIT")
                .containsEntry("ai_failure_reason", null)
                .containsEntry("refusal_model", MAIN)
                .containsEntry("refusal_category", "bio");
        assertThat((BigDecimal) intro.get("cost_usd")).as("청구된 거절 비용").isEqualByComparingTo("5.2");
        assertThat(w9Item(1).text()).contains(SHORT_NOTICE).doesNotContain(FALLBACK_HOOK);
        assertThat(previewMailHtml()).doesNotContain(FALLBACK_HOOK);

        Element row = a2Row(a2(), 1);
        assertThat(a2Cell(row, 5)).startsWith("비용 한도");
        assertThat(a2Refusal(row)).isEqualTo(MAIN + " 거절 · bio · " + EXPLANATION);
    }
}
