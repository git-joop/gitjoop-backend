package com.gitjoop.web.admin;

import static com.gitjoop.web.admin.access.AdminRequests.admin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.gitjoop.core.admin.AdminOverviewQuery;
import com.gitjoop.core.admin.AdminQueryService;
import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.port.AdminBatchPort;
import com.gitjoop.core.port.AdminPrompt;
import com.gitjoop.core.port.BatchStartResult;
import com.gitjoop.core.port.PreviewResendResult;
import com.gitjoop.core.port.ReanalyzeResult;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.admin.AdminAnalysisInputView;
import com.gitjoop.core.view.admin.AdminConfirmView;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminOverviewView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminSettingsView;
import com.gitjoop.mail.send.DailyMailService;
import com.gitjoop.mail.send.OutgoingMail;
import com.gitjoop.web.WebSliceTest;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * BE-041 수용 기준: 관리 페이지 컨트롤러 (02-architecture.md §6.5 "화면과 경로", 05-tickets.md §10.2). 요청은 관리 포트·
 * {@code Host: localhost}(POST는 같은 {@code Origin})로 보낸다({@link com.gitjoop.web.admin.access.AdminRequests}).
 * 조회 서비스·관리 실행 포트·메일 서비스는 {@link WebSliceTest}의 목 빈이고, 템플릿은 §10.2 가짜 데이터({@link AdminSamples})로
 * 실제로 그린다.
 */
@WebSliceTest
class AdminControllerTest {

    static final String HOST = "localhost";
    static final String ORIGIN = "http://localhost";
    static final String DESCRIPTION = "GitHub 탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 매일 아침 8시에 메일로 보내 드려요.";
    static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    static final Set<LocalDate> RUNNING = Set.of(LocalDate.of(2026, 11, 30));

    @Autowired
    MockMvc mvc;

    @Autowired
    AdminQueryService query;

    @Autowired
    AdminOverviewQuery overview;

    @Autowired
    AdminBatchPort batch;

    @Autowired
    DailyMailService mail;

    final AdminSamples samples = new AdminSamples("https://gitjoop.test");
    final AdminHeaderView header = AdminSamples.adminHeader(RunEnvironment.DEVELOPMENT);

    @BeforeEach
    void stubCommon() {
        given(query.header()).willReturn(header);
        given(batch.runningDates()).willReturn(RUNNING);
    }

    // ── 화면 (A1·A2·A4·A5) ─────────────────────────────────────

    /** BE-152: 첫 화면은 운영 현황(A8)이다. */
    @Test
    void GET_admin은_admin_overview와_overview를_넘긴다() throws Exception {
        AdminOverviewView view = samples.adminOverview("default").model();
        given(overview.overview()).willReturn(view);

        mvc.perform(adminGet("/admin"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/overview"))
                .andExpect(model().attribute("overview", view))
                .andExpect(model().attribute("admin", header))
                .andExpect(model().attribute("meta", meta("운영 현황")))
                .andExpect(model().attributeExists("site", "theme"));
    }

    @Test
    void GET_admin_runs는_admin_runs와_runs를_넘기고_지금_도는_날짜를_조회에_넘긴다() throws Exception {
        AdminRunListView runs = samples.adminRuns("list").model();
        given(query.runList(RUNNING)).willReturn(runs);

        mvc.perform(adminGet("/admin/runs"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/runs"))
                .andExpect(model().attribute("runs", runs))
                .andExpect(model().attribute("admin", header))
                .andExpect(model().attribute("meta", meta("날짜별 상태")))
                .andExpect(model().attributeExists("site", "theme"));
    }

    @Test
    void GET_admin_runs_날짜는_admin_run과_run을_넘기고_행이_없어도_200이다() throws Exception {
        AdminRunDetailView run = samples.adminRun("none").model();
        assertThat(run.exists()).isFalse();
        given(query.runDetail(DAY, RUNNING)).willReturn(run);

        mvc.perform(adminGet("/admin/runs/2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/run"))
                .andExpect(model().attribute("run", run))
                .andExpect(model().attribute("admin", header))
                .andExpect(model().attribute("meta", meta(run.summary().dateLabel())));
    }

    @Test
    void GET_admin_runs_날짜는_행이_있는_날도_그린다() throws Exception {
        AdminRunDetailView run = samples.adminRun("failed").model();
        given(query.runDetail(DAY, RUNNING)).willReturn(run);

        mvc.perform(adminGet("/admin/runs/2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("run", run));
    }

    @Test
    void GET_admin_settings는_admin_settings와_settings를_넘긴다() throws Exception {
        AdminSettingsView settings = samples.adminSettings("production").model();
        given(query.settings()).willReturn(settings);

        mvc.perform(adminGet("/admin/settings"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/settings"))
                .andExpect(model().attribute("settings", settings))
                .andExpect(model().attribute("admin", header))
                .andExpect(model().attribute("meta", meta("설정 확인")));
    }

    @Test
    void GET_input은_admin_input과_input을_넘기고_포트의_프롬프트를_조회에_넘긴다() throws Exception {
        AdminAnalysisInputView input = samples.adminInput("default").model();
        Optional<AdminPrompt> prompt = Optional.of(new AdminPrompt("시스템", "사용자"));
        given(batch.analysisInput(DAY, "Owner/Name")).willReturn(prompt);
        given(query.inputView(DAY, "Owner/Name", prompt)).willReturn(Optional.of(input));

        mvc.perform(adminGet("/admin/runs/2026-12-01/repos/Owner/Name/input"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/input"))
                .andExpect(model().attribute("input", input))
                .andExpect(model().attribute("admin", header))
                .andExpect(model().attribute("meta", meta("AI 입력")));
    }

    @Test
    void GET_input은_입력이_없어도_소개_행이_있으면_200이다() throws Exception {
        AdminAnalysisInputView input = samples.adminInput("none").model();
        given(batch.analysisInput(DAY, "Owner/Name")).willReturn(Optional.empty());
        given(query.inputView(DAY, "Owner/Name", Optional.empty())).willReturn(Optional.of(input));

        mvc.perform(adminGet("/admin/runs/2026-12-01/repos/Owner/Name/input"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("input", input));
    }

    @Test
    void GET_input은_그날_소개_행이_없으면_404다() throws Exception {
        given(batch.analysisInput(DAY, "Owner/Name")).willReturn(Optional.empty());
        given(query.inputView(DAY, "Owner/Name", Optional.empty())).willReturn(Optional.empty());

        mvc.perform(adminGet("/admin/runs/2026-12-01/repos/Owner/Name/input")).andExpect(status().isNotFound());
    }

    // ── notice ────────────────────────────────────────────────

    @Test
    void notice_REANALYZED면_notice가_REANALYZED다() throws Exception {
        given(query.runList(RUNNING)).willReturn(samples.adminRuns("list").model());

        mvc.perform(adminGet("/admin/runs?notice=REANALYZED"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("notice", AdminNotice.REANALYZED));
    }

    @Test
    void 모르는_notice와_notice_없음은_null이다() throws Exception {
        given(query.runList(RUNNING)).willReturn(samples.adminRuns("list").model());

        for (String path : new String[] {"/admin/runs?notice=nope", "/admin/runs"}) {
            MvcResult result =
                    mvc.perform(adminGet(path)).andExpect(status().isOk()).andReturn();
            Map<String, Object> model = result.getModelAndView().getModel();
            assertThat(model).containsKey("notice");
            assertThat(model.get("notice")).isNull();
        }
    }

    // ── 날짜 형식 ─────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/admin/runs/2026-1-5",
                "/admin/runs/20261201",
                "/admin/runs/2026-02-30",
                "/admin/runs/2026-1-5/mail",
                "/admin/runs/2026-1-5/repos/Owner/Name/input"
            })
    void 날짜_형식이_틀린_GET은_조회_없이_404다(String path) throws Exception {
        mvc.perform(adminGet(path)).andExpect(status().isNotFound());
        verify(query, never()).runDetail(any(), any());
        verify(query, never()).mailDigest(any());
        verify(query, never()).inputView(any(), any(), any());
        verify(batch, never()).analysisInput(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin/runs/2026-1-5/repos/Owner/Name/reanalyze", "/admin/runs/2026-1-5/preview-mail"})
    void 날짜_형식이_틀린_실행_POST_경로는_실행_없이_404다(String path) throws Exception {
        mvc.perform(adminPost(path)).andExpect(status().isNotFound());
        verify(batch, never()).reanalyze(any(), any());
        verify(batch, never()).resendPreview(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-1-5", "20261201", "2026-02-30", ""})
    void 배치_실행_POST의_날짜_형식이_틀리면_실행_없이_400이다(String date) throws Exception {
        mvc.perform(adminPost("/admin/batch").param("date", date)).andExpect(status().isBadRequest());
        verify(batch, never()).startDailyBatch(any());
    }

    @Test
    void 배치_실행_POST에_날짜가_없으면_400이다() throws Exception {
        mvc.perform(adminPost("/admin/batch")).andExpect(status().isBadRequest());
        verify(batch, never()).startDailyBatch(any());
    }

    // ── 배치 실행 ─────────────────────────────────────────────

    @Test
    void 배치_실행이_STARTED면_303으로_A2의_BATCH_STARTED로_보낸다() throws Exception {
        given(batch.startDailyBatch(DAY)).willReturn(BatchStartResult.STARTED);

        mvc.perform(adminPost("/admin/batch").param("date", "2026-12-01"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/admin/runs/2026-12-01?notice=BATCH_STARTED"));
        verify(batch).startDailyBatch(DAY);
    }

    @ParameterizedTest
    @EnumSource(BatchStartResult.class)
    void 배치_실행_결과마다_AdminNotice로_바뀐다(BatchStartResult result) throws Exception {
        given(batch.startDailyBatch(DAY)).willReturn(result);

        mvc.perform(adminPost("/admin/batch").param("date", "2026-12-01"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(
                                HttpHeaders.LOCATION,
                                "/admin/runs/2026-12-01?notice="
                                        + AdminNotice.from(result).name()));
    }

    @Test
    void 확인이_필요하고_confirm이_없으면_확인_화면이고_실행하지_않는다() throws Exception {
        AdminConfirmView confirm = samples.adminConfirm("default").model();
        given(query.batchNeedsConfirmation()).willReturn(true);
        given(query.confirm(DAY)).willReturn(confirm);

        mvc.perform(adminPost("/admin/batch").param("date", "2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/confirm"))
                .andExpect(model().attribute("confirm", confirm))
                .andExpect(model().attribute("admin", header))
                .andExpect(model().attribute("meta", meta("실행 확인")));
        verify(batch, never()).startDailyBatch(any());
    }

    @Test
    void 확인이_필요할_때_confirm이_yes가_아니면_실행하지_않는다() throws Exception {
        given(query.batchNeedsConfirmation()).willReturn(true);
        given(query.confirm(DAY)).willReturn(samples.adminConfirm("default").model());

        mvc.perform(adminPost("/admin/batch").param("date", "2026-12-01").param("confirm", "no"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/confirm"));
        verify(batch, never()).startDailyBatch(any());
    }

    @Test
    void 확인이_필요해도_confirm_yes면_실행한다() throws Exception {
        given(query.batchNeedsConfirmation()).willReturn(true);
        given(batch.startDailyBatch(DAY)).willReturn(BatchStartResult.STARTED);

        mvc.perform(adminPost("/admin/batch").param("date", "2026-12-01").param("confirm", "yes"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/admin/runs/2026-12-01?notice=BATCH_STARTED"));
        verify(batch).startDailyBatch(DAY);
    }

    // ── 다시 분석 ─────────────────────────────────────────────

    @Test
    void 다시_분석이_DONE이면_303으로_그_레포_행의_REANALYZED로_보낸다() throws Exception {
        given(batch.reanalyze(DAY, "owner/name")).willReturn(ReanalyzeResult.DONE);

        mvc.perform(adminPost("/admin/runs/2026-12-01/repos/owner/name/reanalyze"))
                .andExpect(status().isSeeOther())
                .andExpect(
                        header().string(HttpHeaders.LOCATION, "/admin/runs/2026-12-01?notice=REANALYZED#owner--name"));
        verify(batch).reanalyze(DAY, "owner/name");
    }

    @ParameterizedTest
    @EnumSource(value = ReanalyzeResult.class, names = "NOT_FOUND", mode = EnumSource.Mode.EXCLUDE)
    void 다시_분석_결과마다_AdminNotice로_바뀐다(ReanalyzeResult result) throws Exception {
        given(batch.reanalyze(DAY, "owner/name")).willReturn(result);

        mvc.perform(adminPost("/admin/runs/2026-12-01/repos/owner/name/reanalyze"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(
                                HttpHeaders.LOCATION,
                                "/admin/runs/2026-12-01?notice="
                                        + AdminNotice.from(result).name() + "#owner--name"));
    }

    @Test
    void 다시_분석이_NOT_FOUND면_404다() throws Exception {
        given(batch.reanalyze(DAY, "owner/name")).willReturn(ReanalyzeResult.NOT_FOUND);

        mvc.perform(adminPost("/admin/runs/2026-12-01/repos/owner/name/reanalyze"))
                .andExpect(status().isNotFound());
    }

    // ── 미리보기 다시 보내기 ──────────────────────────────────

    @Test
    void 미리보기_다시_보내기가_SENT면_303으로_PREVIEW_SENT로_보낸다() throws Exception {
        given(batch.resendPreview(DAY)).willReturn(PreviewResendResult.SENT);

        mvc.perform(adminPost("/admin/runs/2026-12-01/preview-mail"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/admin/runs/2026-12-01?notice=PREVIEW_SENT"));
        verify(batch).resendPreview(DAY);
    }

    @ParameterizedTest
    @EnumSource(value = PreviewResendResult.class, names = "NOT_FOUND", mode = EnumSource.Mode.EXCLUDE)
    void 미리보기_다시_보내기_결과마다_AdminNotice로_바뀐다(PreviewResendResult result) throws Exception {
        given(batch.resendPreview(DAY)).willReturn(result);

        mvc.perform(adminPost("/admin/runs/2026-12-01/preview-mail"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(
                                HttpHeaders.LOCATION,
                                "/admin/runs/2026-12-01?notice="
                                        + AdminNotice.from(result).name()));
    }

    @Test
    void 미리보기_다시_보내기가_NOT_FOUND면_404다() throws Exception {
        given(batch.resendPreview(DAY)).willReturn(PreviewResendResult.NOT_FOUND);

        mvc.perform(adminPost("/admin/runs/2026-12-01/preview-mail")).andExpect(status().isNotFound());
    }

    // ── A3 메일 보기 ──────────────────────────────────────────

    @Test
    void A3는_미리보기_메일_HTML을_text_html로_돌려준다() throws Exception {
        DigestView digest = new DigestSamples("https://gitjoop.test").digestFull();
        String html = "<!DOCTYPE html><html><body>오늘 주운 레포</body></html>";
        given(query.mailDigest(DAY)).willReturn(Optional.of(digest));
        given(mail.composePreview(digest))
                .willReturn(new OutgoingMail("from@gitjoop.test", "operator@gitjoop.test", "제목", html, "본문", Map.of()));

        mvc.perform(adminGet("/admin/runs/2026-12-01/mail"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/html;charset=UTF-8"))
                .andExpect(content().string(html));
    }

    @Test
    void A3는_소개_행이_없으면_404다() throws Exception {
        given(query.mailDigest(DAY)).willReturn(Optional.empty());

        mvc.perform(adminGet("/admin/runs/2026-12-01/mail")).andExpect(status().isNotFound());
        verifyNoInteractions(mail);
    }

    // ── 접속 제한 (BE-037 필터) ───────────────────────────────

    @Test
    void 일반_포트로_온_GET_admin은_404이고_조회하지_않는다() throws Exception {
        mvc.perform(get("/admin").header(HttpHeaders.HOST, "localhost:8080")).andExpect(status().isNotFound());
        verify(query, never()).runList(any());
    }

    // ── 도우미 ────────────────────────────────────────────────

    private static MockHttpServletRequestBuilder adminGet(String path) {
        return admin(get(path), HOST);
    }

    private static MockHttpServletRequestBuilder adminPost(String path) {
        return admin(post(path), HOST).header(HttpHeaders.ORIGIN, ORIGIN);
    }

    private static PageMeta meta(String screenName) {
        String title = screenName + " · 관리 · 깃줍";
        return new PageMeta(title, title, DESCRIPTION, true, null);
    }

    @Test
    void 리다이렉트_주소에는_모델_속성을_붙이지_않는다() throws Exception {
        given(batch.startDailyBatch(DAY)).willReturn(BatchStartResult.STARTED);

        mvc.perform(adminPost("/admin/batch").param("date", "2026-12-01").param("notice", "REANALYZED"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/admin/runs/2026-12-01?notice=BATCH_STARTED"));
    }
}
