package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.view.admin.AdminRepoCallView;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminSettingsView;
import com.gitjoop.web.WebSliceTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-044 수용 기준: 관리 화면의 글을 쓴 AI 모델·거절 줄(A2), 거절 시 다시 요청할 모델(A5), 호출 모델·거절 줄(A7). 04-ui-design.md §10.2 A2·A5·A7,
 * §10.3 표 머리. {@code local} 미리 보기 주소로 BE-107의 AdminSamples 시나리오를 그린다.
 */
@WebSliceTest
@ActiveProfiles("local")
class AdminModelRefusalPagesTest {

    static final String FALLBACK_MODEL = "claude-opus-4-8";

    @Autowired
    MockMvc mvc;

    final AdminSamples samples = new AdminSamples("https://gitjoop.test");

    Document render(String template, String scenario) throws Exception {
        String html = mvc.perform(get("/_dev/preview/" + template).param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return Jsoup.parse(html);
    }

    /** 레포 행 바로 아래 접는 영역. */
    static Element detailsOf(Document doc, String anchorId) {
        Element row = Objects.requireNonNull(doc.getElementById(anchorId), anchorId);
        Element detail = Objects.requireNonNull(row.nextElementSibling(), anchorId);
        assertThat(detail.hasClass("repo-detail")).as(anchorId).isTrue();
        return Objects.requireNonNull(detail.selectFirst("details"), anchorId);
    }

    // ── A2 날짜 상세 ───────────────────────────────────────────

    @Test
    void A2_레포_표_머리는_짧은_소개_사유_뒤에_AI_모델이다() throws Exception {
        Document doc = render("admin/run", "failed");
        assertThat(doc.select("table.repos thead th").eachText())
                .containsExactly(
                        "순위", "저장소", "구분", "분량", "AI를 부르지 않은 이유", "짧은 소개 사유", "AI 모델", "비용", "분석 시각", "AI 입력", "다시 분석");
        assertThat(doc.select("tr.repo-detail > td").eachAttr("colspan")).containsOnly("11");
    }

    @Test
    void A2_AI_모델_칸은_aiModel이고_없으면_빈_칸이다() throws Exception {
        Document doc = render("admin/run", "failed");
        List<AdminRepoView> repos = samples.adminRun("failed").model().repos();
        assertThat(repos).anyMatch(r -> r.aiModel() == null).anyMatch(r -> r.aiModel() != null);
        for (AdminRepoView repo : repos) {
            Elements cells =
                    Objects.requireNonNull(doc.getElementById(repo.anchorId())).select("> td");
            assertThat(cells).as(repo.fullName()).hasSize(11);
            Element model = cells.get(6);
            assertThat(model.text()).as(repo.fullName()).isEqualTo(Objects.toString(repo.aiModel(), ""));
            assertThat(model.children()).as(repo.fullName()).isEmpty();
        }
    }

    @Test
    void A2_failed에서_거절_뒤_다시_요청한_행에_claude_opus_4_8과_거절_줄이_보인다() throws Exception {
        Document doc = render("admin/run", "failed");
        List<AdminRepoView> retried = samples.adminRun("failed").model().repos().stream()
                .filter(r -> FALLBACK_MODEL.equals(r.aiModel()) && r.refusal() != null)
                .toList();
        assertThat(retried).isNotEmpty();
        for (AdminRepoView repo : retried) {
            Element row = Objects.requireNonNull(doc.getElementById(repo.anchorId()));
            assertThat(row.select("> td").get(6).text()).isEqualTo(FALLBACK_MODEL);
            Element details = detailsOf(doc, repo.anchorId());
            Element first = Objects.requireNonNull(
                    Objects.requireNonNull(details.selectFirst("> summary")).nextElementSibling());
            assertThat(first.tagName()).as(repo.fullName()).isEqualTo("p");
            assertThat(first.text()).as(repo.fullName()).isEqualTo(repo.refusal());
            assertThat(details.select("> p")).as(repo.fullName()).hasSize(1);
        }
    }

    @Test
    void A2_거절_없는_행에는_거절_줄이_없다() throws Exception {
        Document doc = render("admin/run", "failed");
        List<AdminRepoView> plain = samples.adminRun("failed").model().repos().stream()
                .filter(r -> r.refusal() == null)
                .toList();
        assertThat(plain).isNotEmpty();
        for (AdminRepoView repo : plain) {
            Element details = detailsOf(doc, repo.anchorId());
            assertThat(details.select("> p")).as(repo.fullName()).isEmpty();
            assertThat(details.text()).as(repo.fullName()).doesNotContain(" 거절 · ");
        }
    }

    // ── A5 설정 확인 ───────────────────────────────────────────

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"production", "development"})
    void A5에_AI_모델_다음_거절_시_다시_요청할_모델_행이_있다(String scenario) throws Exception {
        Document doc = render("admin/settings", scenario);
        AdminSettingsView settings = samples.adminSettings(scenario).model();
        assertThat(settings.llmFallbackModel()).isEqualTo(FALLBACK_MODEL);
        List<String> rows = doc.select("table.settings:not(.secrets) tr").stream()
                .map(tr -> tr.select("th").text() + " · " + tr.select("td").text())
                .toList();
        int model = rows.indexOf("AI 모델 · " + settings.llmModel());
        assertThat(model).isNotNegative();
        assertThat(rows.get(model + 1)).isEqualTo("거절 시 다시 요청할 모델 · claude-opus-4-8");
        assertThat(rows.get(model + 2)).startsWith("effort · ");
    }

    // ── A7 레포 상세 ───────────────────────────────────────────

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"described", "hidden", "none"})
    void A7_호출_표_머리는_날짜_종류_상태_모델_판단_결과와_이유_비용_실패_이유다(String scenario) throws Exception {
        Document doc = render("admin/repo", scenario);
        assertThat(doc.select("table.calls thead th").eachText())
                .containsExactly("날짜", "종류", "상태", "모델", "판단 결과와 이유", "비용", "실패 이유");
        assertThat(doc.select("table.calls tr.repo-detail > td").eachAttr("colspan"))
                .containsOnly("7");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"described", "hidden", "none"})
    void A7_모델_칸은_model이고_거절이면_실패_이유_아래_줄에_거절이_있다(String scenario) throws Exception {
        Document doc = render("admin/repo", scenario);
        List<AdminRepoCallView> calls = samples.adminRepo(scenario).model().calls();
        List<Element> rows = doc.select("table.calls tbody tr.call");
        assertThat(rows).hasSameSizeAs(calls);
        for (int i = 0; i < calls.size(); i++) {
            AdminRepoCallView call = calls.get(i);
            Elements cells = rows.get(i).select("> td");
            assertThat(cells).hasSize(7);
            assertThat(cells.get(3).text()).isEqualTo(Objects.toString(call.model(), ""));
            Element failure = cells.get(6);
            Elements refusal = failure.select("> .reason-detail");
            if (call.refusal() == null) {
                assertThat(refusal).as("%s %d", scenario, i).isEmpty();
                assertThat(failure.text()).isEqualTo(Objects.toString(call.failureReason(), ""));
            } else {
                assertThat(refusal.eachText()).containsExactly(call.refusal());
                assertThat(failure.child(0).text()).isEqualTo(call.failureReason());
                assertThat(failure.child(1)).isSameAs(refusal.first());
            }
        }
    }

    @Test
    void A7_hidden에는_거절한_호출과_거절_뒤_다시_요청한_호출이_있다() throws Exception {
        Document doc = render("admin/repo", "hidden");
        List<String> models =
                doc.select("table.calls tbody tr.call > td:nth-child(4)").eachText();
        assertThat(models).contains(FALLBACK_MODEL + " (거절 뒤 다시 요청)", "claude-opus-5-5");
        assertThat(doc.select("table.calls tbody tr.call > td:nth-child(7) > .reason-detail")
                        .eachText())
                .singleElement()
                .satisfies(t -> assertThat(t).startsWith("claude-opus-5-5 거절 · cyber"));
    }
}
