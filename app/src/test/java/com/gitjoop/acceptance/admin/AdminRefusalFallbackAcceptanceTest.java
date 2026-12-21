package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.batch.llm.LlmRequest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-029: 관리 페이지의 거절 시 다시 요청 (DEC-45, F-038, 02-architecture.md §6.5, 04-ui-design.md §10.2).
 * 다시 분석에서 주 모델이 거절하고 다시 요청이 성공하면 웹 소개가 바뀐다. A5에 거절 시 다시 요청할 모델이 보인다.
 */
class AdminRefusalFallbackAcceptanceTest extends AdminAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 24);
    private static final String MAIN = "claude-opus-5-5";
    private static final String FALLBACK = "claude-opus-4-8";
    private static final String EXPLANATION = "사이버 보안 분류기가 이 요청을 막았어요";
    private static final String NEW_HOOK = "거절 뒤 다시 요청으로 새로 나온 hook";
    private static final String REANALYZE_URL = "/admin/runs/" + DAY + "/repos/owner2/repo2/reanalyze";

    private String archive() throws Exception {
        MvcResult result = mvc.perform(get("/archive/" + DAY).header(HttpHeaders.HOST, "localhost"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("F-038·DEC-45: 다시 분석에서 주 모델이 거절하고 다시 요청이 성공하면 W9 소개가 바뀌고 A2에 다시 요청 모델과 거절 줄이 보인다")
    void reanalyzeRefusalThenFallbackUpdatesArchive() throws Exception {
        givenNormalDay();
        // 2위는 읽을 수 없는 응답으로 짧은 소개(AI 실패)가 된다. 거절이 아니라 다시 요청하지 않는다
        llm.forPrompt(promptKey(repoOf(2)), Behavior.success("JSON이 아니에요"));
        runBatch(DAY);
        assertThat(status(DAY)).isEqualTo("SENT");
        assertThat(archive()).doesNotContain(NEW_HOOK);
        llm.reset();
        llm.forPrompt(
                promptKey(repoOf(2)), Behavior.refusal("cyber", EXPLANATION), Behavior.success(analysis(NEW_HOOK)));

        Page page = adminPost(REANALYZE_URL);

        assertThat(page.location()).isEqualTo("/admin/runs/" + DAY + "?notice=REANALYZED#owner2--repo2");
        assertThat(llm.requests())
                .extracting(LlmRequest::model)
                .containsExactly(LlmRequest.Model.MAIN, LlmRequest.Model.FALLBACK);
        assertThat(llm.requests().get(1)).isEqualTo(llm.requests().get(0).toFallback());
        assertThat(archive()).as("W9에 다시 요청 모델이 쓴 소개").contains(NEW_HOOK);

        Document a2 = Jsoup.parse(follow(page).html());
        assertThat(a2.text()).contains("다시 분석했어요");
        Element row = a2.selectFirst("tr.repo[id=owner2--repo2]");
        assertThat(row).isNotNull();
        assertThat(row.select("> td").get(3).text()).isEqualTo("전체 소개");
        assertThat(row.select("> td").get(6).text()).as("A2 AI 모델").isEqualTo(FALLBACK);
        Element details = row.nextElementSibling().selectFirst("details");
        assertThat(details.selectFirst("> p").text()).isEqualTo(MAIN + " 거절 · cyber · " + EXPLANATION);
        assertThat(details.select("h3").eachText()).as("실패 이유 없음").doesNotContain("AI 실패 이유");
    }

    @Test
    @DisplayName("DEC-45: A5 설정 확인에 거절 시 다시 요청할 모델이 보인다")
    void settingsShowFallbackModel() throws Exception {
        Page page = adminGet("/admin/settings");

        assertThat(page.status()).isEqualTo(200);
        Document doc = Jsoup.parse(page.html());
        Element th = doc.selectFirst("th:containsOwn(거절 시 다시 요청할 모델)");
        assertThat(th).as("A5 거절 시 다시 요청할 모델 줄").isNotNull();
        assertThat(th.nextElementSibling().text()).isEqualTo(FALLBACK);
        Element mainModel = doc.selectFirst("th:matchesOwn(^AI 모델$)");
        assertThat(mainModel.nextElementSibling().text()).isEqualTo(MAIN);
    }
}
