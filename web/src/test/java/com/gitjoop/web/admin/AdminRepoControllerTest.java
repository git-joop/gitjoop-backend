package com.gitjoop.web.admin;

import static com.gitjoop.web.admin.access.AdminRequests.admin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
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

import com.gitjoop.core.admin.AdminQueryService;
import com.gitjoop.core.admin.AdminRepoCorrectionService;
import com.gitjoop.core.admin.AdminRepoImageService;
import com.gitjoop.core.admin.AdminRepoQuery;
import com.gitjoop.core.admin.CorrectionResult;
import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.port.RepoDescriptionPort;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.port.RepoDescriptionRunResult;
import com.gitjoop.core.port.RepoInfoRefreshPort;
import com.gitjoop.core.port.RepoInfoRefreshResult;
import com.gitjoop.core.repoimage.ServedRepoImage;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRepoListView;
import com.gitjoop.core.view.admin.AdminRepoPageView;
import com.gitjoop.web.WebSliceTest;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * BE-070 수용 기준: 관리 페이지 레포 화면(A6·A7)과 실행 경로(02-architecture.md §6.5, 04-ui-design.md §10.3). 요청은 관리 포트·
 * {@code Host: localhost}(POST는 같은 {@code Origin})로 보낸다. 조회 서비스·포트는 {@link WebSliceTest}의 목 빈이다.
 */
@WebSliceTest
class AdminRepoControllerTest {

    static final String HOST = "localhost";
    static final String ORIGIN = "http://localhost";
    static final String DESCRIPTION = "GitHub 탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 매일 아침 8시에 메일로 보내 드려요.";

    @Autowired
    MockMvc mvc;

    @Autowired
    AdminQueryService admin;

    @Autowired
    AdminRepoQuery query;

    @Autowired
    AdminRepoImageService images;

    @Autowired
    AdminRepoCorrectionService corrections;

    @Autowired
    RepoInfoRefreshPort repoInfo;

    @Autowired
    RepoDescriptionPort descriptions;

    final AdminSamples samples = new AdminSamples("https://gitjoop.test");
    final AdminHeaderView header = AdminSamples.adminHeader(RunEnvironment.DEVELOPMENT);

    @BeforeEach
    void stubCommon() {
        given(admin.header()).willReturn(header);
    }

    // ── A6·A7 ────────────────────────────────────────────────

    @Test
    void GET_admin_repos는_admin_repos와_repos를_넘기고_q를_조회에_넘긴다() throws Exception {
        AdminRepoListView repos = samples.adminRepos("search").model();
        given(query.repoList("turbo")).willReturn(repos);

        mvc.perform(adminGet("/admin/repos").param("q", "turbo").param("notice", "REPO_INFO_STARTED"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/repos"))
                .andExpect(model().attribute("repos", repos))
                .andExpect(model().attribute("admin", header))
                .andExpect(model().attribute("notice", AdminNotice.REPO_INFO_STARTED))
                .andExpect(model().attribute("meta", meta("저장소")))
                .andExpect(model().attributeExists("site", "theme"));
    }

    @Test
    void GET_admin_repos는_q가_없으면_null을_넘긴다() throws Exception {
        AdminRepoListView repos = samples.adminRepos("list").model();
        given(query.repoList(null)).willReturn(repos);

        mvc.perform(adminGet("/admin/repos")).andExpect(status().isOk()).andExpect(model().attribute("repos", repos));
    }

    @Test
    void GET_A7은_admin_repo와_repo를_넘긴다() throws Exception {
        AdminRepoPageView repo = samples.adminRepo("described").model();
        given(query.repoPage("acme", "turbo-lint")).willReturn(Optional.of(repo));

        mvc.perform(adminGet("/admin/repos/acme/turbo-lint"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/repo"))
                .andExpect(model().attribute("repo", repo))
                .andExpect(model().attribute("admin", header))
                .andExpect(model().attribute("meta", meta("acme/turbo-lint")));
    }

    @Test
    void 메뉴에_레포가_날짜별_상태와_설정_확인_사이에_있다() throws Exception {
        given(query.repoList(null)).willReturn(samples.adminRepos("list").model());

        String html = mvc.perform(adminGet("/admin/repos"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(Jsoup.parse(html).select("nav.menu a"))
                .extracting(a -> a.text() + " " + a.attr("href"))
                .containsExactly(
                        "운영 현황 /admin",
                        "날짜별 상태 /admin/runs",
                        "저장소 /admin/repos",
                        "문의 /admin/inquiries",
                        "설정 확인 /admin/settings");
    }

    @Test
    void GET_A7은_아카이브_레포가_아니면_404다() throws Exception {
        given(query.repoPage(anyString(), anyString())).willReturn(Optional.empty());

        mvc.perform(adminGet("/admin/repos/acme/missing")).andExpect(status().isNotFound());
    }

    // ── 관리용 레포 이미지 ───────────────────────────────────────

    @Test
    void 관리용_이미지는_바이트와_형식을_no_store로_준다() throws Exception {
        byte[] bytes = {1, 2, 3};
        given(images.image("acme/turbo-lint")).willReturn(Optional.of(new ServedRepoImage(bytes, "image/jpeg")));

        mvc.perform(adminGet("/admin/repos/acme/turbo-lint/image"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().bytes(bytes));
    }

    @Test
    void 관리용_이미지_행이_없으면_404다() throws Exception {
        given(images.image(anyString())).willReturn(Optional.empty());

        mvc.perform(adminGet("/admin/repos/acme/turbo-lint/image")).andExpect(status().isNotFound());
    }

    // ── 실행 POST ────────────────────────────────────────────

    @ParameterizedTest
    @EnumSource(RepoInfoRefreshResult.class)
    void 레포_정보_갱신은_포트를_부르고_A6으로_303(RepoInfoRefreshResult result) throws Exception {
        given(repoInfo.refreshRepoInfoNow()).willReturn(result);

        mvc.perform(adminPost("/admin/repo-info/refresh"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(
                                HttpHeaders.LOCATION,
                                "/admin/repos?notice="
                                        + AdminNotice.from(result).name()));
        verify(repoInfo).refreshRepoInfoNow();
    }

    @Test
    void 레포_정보_갱신_STARTED_안내는_맡겼어요_끝난_뒤_시작해요다() throws Exception {
        given(repoInfo.refreshRepoInfoNow()).willReturn(RepoInfoRefreshResult.STARTED);

        mvc.perform(adminPost("/admin/repo-info/refresh"))
                .andExpect(header().string(HttpHeaders.LOCATION, "/admin/repos?notice=REPO_INFO_STARTED"));
        assertThat(AdminNotice.REPO_INFO_STARTED.label())
                .startsWith("저장소 정보 갱신을 맡겼어요.")
                .contains("끝난 뒤 시작해요");
    }

    @ParameterizedTest
    @EnumSource(RepoDescriptionRunResult.class)
    void 레포_설명_작업은_포트를_부르고_A6으로_303(RepoDescriptionRunResult result) throws Exception {
        given(descriptions.runRepoDescriptionsNow()).willReturn(result);

        mvc.perform(adminPost("/admin/repo-descriptions/run"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(
                                HttpHeaders.LOCATION,
                                "/admin/repos?notice="
                                        + AdminNotice.from(result).name()));
        verify(descriptions).runRepoDescriptionsNow();
    }

    @ParameterizedTest
    @EnumSource(value = RepoDescriptionRegenerateResult.class, names = "NOT_FOUND", mode = EnumSource.Mode.EXCLUDE)
    void 다시_만들기는_저장된_이름으로_포트를_부르고_A7로_303(RepoDescriptionRegenerateResult result) throws Exception {
        given(query.archivedFullName("ACME", "Turbo-Lint")).willReturn(Optional.of("acme/turbo-lint"));
        given(descriptions.regenerateDescription("acme/turbo-lint")).willReturn(result);

        mvc.perform(adminPost("/admin/repos/ACME/Turbo-Lint/description"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(
                                HttpHeaders.LOCATION,
                                "/admin/repos/acme/turbo-lint?notice="
                                        + AdminNotice.from(result).name()));
        verify(descriptions).regenerateDescription("acme/turbo-lint");
    }

    @Test
    void 다시_만들기는_아카이브_레포가_아니면_부르지_않고_404다() throws Exception {
        given(query.archivedFullName(anyString(), anyString())).willReturn(Optional.empty());

        mvc.perform(adminPost("/admin/repos/acme/missing/description")).andExpect(status().isNotFound());
        verifyNoInteractions(descriptions);
    }

    @Test
    void 다시_만들기가_NOT_FOUND면_404다() throws Exception {
        given(query.archivedFullName("acme", "gone")).willReturn(Optional.of("acme/gone"));
        given(descriptions.regenerateDescription("acme/gone")).willReturn(RepoDescriptionRegenerateResult.NOT_FOUND);

        mvc.perform(adminPost("/admin/repos/acme/gone/description")).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "false"})
    void 이미지_숨기기_풀기는_A7로_303(String hidden) throws Exception {
        boolean hide = Boolean.parseBoolean(hidden);
        AdminNotice notice = hide ? AdminNotice.IMAGE_HIDDEN : AdminNotice.IMAGE_SHOWN;
        given(query.archivedFullName("acme", "turbo-lint")).willReturn(Optional.of("acme/turbo-lint"));
        given(images.setHidden("acme/turbo-lint", hide)).willReturn(Optional.of(notice));

        mvc.perform(adminPost("/admin/repos/acme/turbo-lint/image").param("hidden", hidden))
                .andExpect(status().isSeeOther())
                .andExpect(
                        header().string(HttpHeaders.LOCATION, "/admin/repos/acme/turbo-lint?notice=" + notice.name()));
        verify(images).setHidden("acme/turbo-lint", hide);
    }

    @Test
    void 이미지_행이_없으면_IMAGE_NONE으로_303() throws Exception {
        given(query.archivedFullName("acme", "turbo-lint")).willReturn(Optional.of("acme/turbo-lint"));
        given(images.setHidden("acme/turbo-lint", true)).willReturn(Optional.of(AdminNotice.IMAGE_NONE));

        mvc.perform(adminPost("/admin/repos/acme/turbo-lint/image").param("hidden", "true"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/admin/repos/acme/turbo-lint?notice=IMAGE_NONE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "yes", "TRUE"})
    void 이미지_hidden_값이_true_false가_아니면_400이다(String hidden) throws Exception {
        mvc.perform(adminPost("/admin/repos/acme/turbo-lint/image").param("hidden", hidden))
                .andExpect(status().isBadRequest());
        mvc.perform(adminPost("/admin/repos/acme/turbo-lint/image")).andExpect(status().isBadRequest());
        verify(images, never()).setHidden(anyString(), anyBoolean());
    }

    @Test
    void 이미지_숨기기는_아카이브_레포가_아니면_404다() throws Exception {
        given(query.archivedFullName(anyString(), anyString())).willReturn(Optional.empty());

        mvc.perform(adminPost("/admin/repos/acme/missing/image").param("hidden", "true"))
                .andExpect(status().isNotFound());
        verify(images, never()).setHidden(anyString(), anyBoolean());
    }

    // ── 레포 교정 (BE-153) ─────────────────────────────────────

    static final String CORRECTION = "/admin/repos/ACME/Turbo-Lint/correction";

    private void archived() {
        given(query.archivedFullName("ACME", "Turbo-Lint")).willReturn(Optional.of("acme/turbo-lint"));
    }

    @ParameterizedTest
    @CsvSource({"SAVED, CORRECTION_SAVED", "NO_DESCRIPTION, CORRECTION_NO_DESCRIPTION"})
    void 교정_저장은_보낸_값을_그대로_넘기고_A7로_303(CorrectionResult result, AdminNotice notice) throws Exception {
        archived();
        given(corrections.save("acme/turbo-lint", DescriptionCategory.MEDIA, " 고친\n문장 "))
                .willReturn(result);

        mvc.perform(adminPost(CORRECTION).param("category", "MEDIA").param("summary", " 고친\n문장 "))
                .andExpect(status().isSeeOther())
                .andExpect(
                        header().string(HttpHeaders.LOCATION, "/admin/repos/acme/turbo-lint?notice=" + notice.name()));
    }

    @Test
    void 교정_저장이_거절되면_400이고_A7에_보낸_값이_남는다() throws Exception {
        archived();
        AdminRepoPageView rejected = samples.adminRepo("correction-error").model();
        given(corrections.save("acme/turbo-lint", DescriptionCategory.AUTOMATION, ""))
                .willReturn(CorrectionResult.SUMMARY_BLANK);
        given(query.rejectedPage(
                        "ACME", "Turbo-Lint", DescriptionCategory.AUTOMATION, "", CorrectionResult.SUMMARY_BLANK))
                .willReturn(Optional.of(rejected));

        mvc.perform(adminPost(CORRECTION).param("category", "AUTOMATION"))
                .andExpect(status().isBadRequest())
                .andExpect(view().name("admin/repo"))
                .andExpect(model().attribute("repo", rejected))
                .andExpect(model().attribute("meta", meta("acme/turbo-lint")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "media", "MEDIA ", "NOPE", "0"})
    void 교정의_분류가_8개_이름이_아니면_400이고_저장하지_않는다(String category) throws Exception {
        archived();

        mvc.perform(adminPost(CORRECTION).param("category", category).param("summary", "문장"))
                .andExpect(status().isBadRequest());
        mvc.perform(adminPost(CORRECTION).param("summary", "문장")).andExpect(status().isBadRequest());
        verifyNoInteractions(corrections);
    }

    @ParameterizedTest
    @CsvSource({"true, CORRECTION_RESET", "false, CORRECTION_NO_DESCRIPTION"})
    void 되돌리기는_A7로_303(boolean described, AdminNotice notice) throws Exception {
        archived();
        given(corrections.reset("acme/turbo-lint")).willReturn(described);

        mvc.perform(adminPost(CORRECTION + "/reset"))
                .andExpect(status().isSeeOther())
                .andExpect(
                        header().string(HttpHeaders.LOCATION, "/admin/repos/acme/turbo-lint?notice=" + notice.name()));
    }

    @Test
    void 교정과_되돌리기는_아카이브_레포가_아니면_404다() throws Exception {
        given(query.archivedFullName(anyString(), anyString())).willReturn(Optional.empty());

        mvc.perform(adminPost(CORRECTION).param("category", "MEDIA").param("summary", "문장"))
                .andExpect(status().isNotFound());
        mvc.perform(adminPost(CORRECTION + "/reset")).andExpect(status().isNotFound());
        verifyNoInteractions(corrections);
    }

    @ParameterizedTest
    @ValueSource(strings = {CORRECTION, CORRECTION + "/reset"})
    void 교정_경로는_일반_포트면_404이고_Origin이_다르거나_없으면_403이다(String path) throws Exception {
        archived();

        mvc.perform(post(path)
                        .param("category", "MEDIA")
                        .param("summary", "문장")
                        .header(HttpHeaders.HOST, "localhost:8080")
                        .header(HttpHeaders.ORIGIN, "http://localhost:8080"))
                .andExpect(status().isNotFound());
        mvc.perform(admin(post(path), HOST)
                        .param("category", "MEDIA")
                        .param("summary", "문장")
                        .header(HttpHeaders.ORIGIN, "https://evil.test"))
                .andExpect(status().isForbidden());
        mvc.perform(admin(post(path), HOST).param("category", "MEDIA").param("summary", "문장"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(corrections);
    }

    // ── 접속 제한 (BE-037 필터) ───────────────────────────────

    @Test
    void 일반_포트로_온_레포_경로는_404이고_조회_실행하지_않는다() throws Exception {
        mvc.perform(get("/admin/repos").header(HttpHeaders.HOST, "localhost:8080"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/admin/repos/acme/turbo-lint").header(HttpHeaders.HOST, "localhost:8080"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/admin/repos/acme/turbo-lint/image").header(HttpHeaders.HOST, "localhost:8080"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/admin/repo-info/refresh")
                        .header(HttpHeaders.HOST, "localhost:8080")
                        .header(HttpHeaders.ORIGIN, "http://localhost:8080"))
                .andExpect(status().isNotFound());
        verify(query, never()).repoList(any());
        verify(query, never()).repoPage(anyString(), anyString());
        verifyNoInteractions(images, repoInfo);
    }

    @Test
    void 다른_사이트의_POST는_403이고_실행하지_않는다() throws Exception {
        mvc.perform(admin(post("/admin/repo-descriptions/run"), HOST).header(HttpHeaders.ORIGIN, "https://evil.test"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(descriptions);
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
}
