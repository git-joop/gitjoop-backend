package com.gitjoop.web.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.digest.HomePreviews;
import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.HomeSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.sample.SampleCommon;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.HomeRepoView;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeForm;
import com.gitjoop.web.WebSliceTest;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** BE-011 수용 기준: 첫 화면·아카이브·레포 상세·처리방침 (02-architecture.md §6.1·§6.2). */
@WebSliceTest
@TestPropertySource(properties = "gitjoop.site.contact=hello@gitjoop.test")
class ArchiveControllerTest {

    static final String DEFAULT_DESCRIPTION = "GitHub Trending을 매일 한국어로 정리해 메일로 보내 드려요.";

    @Autowired
    MockMvc mvc;
    /** {@link WebSliceTest}가 목 빈으로 둔다 (gitjoop-docs#59). 테스트마다 초기화된다. */
    @Autowired
    ArchiveQueryService archive;

    final DigestSamples samples = new DigestSamples("https://gitjoop.test");
    final ArchiveSamples archives = new ArchiveSamples("https://gitjoop.test");
    final RepoPageSamples repoPages = new RepoPageSamples("https://gitjoop.test");

    // ── GET / (W1) ───────────────────────────────────────────────────

    @Test
    void 첫_화면은_공개된_날이_있으면_최근_latest와_빈_폼을_넘긴다() throws Exception {
        DigestView digest = samples.digestFull();
        given(archive.home()).willReturn(Optional.of(home(digest)));

        MvcResult result = mvc.perform(get("/").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/home"))
                .andExpect(model().attributeDoesNotExist("digest"))
                .andExpect(model().attribute("form", SubscribeForm.blank()))
                .andExpect(model().attribute("meta", new PageMeta("깃줍", DEFAULT_DESCRIPTION, false)))
                .andExpect(model().attributeExists("site", "theme"))
                .andReturn();
        // errors는 넣지 않아도 된다 (gitjoop-docs#19). 넣는다면 비어 있어야 한다.
        Object errors = result.getModelAndView().getModel().get("errors");
        assertThat(errors == null || ((Collection<?>) errors).isEmpty()).isTrue();
    }

    @Test
    void 첫_화면은_공개된_날이_없으면_latest_null과_빈_폼을_넘긴다() throws Exception {
        given(archive.home()).willReturn(Optional.empty());

        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/home"))
                .andExpect(model().attribute("form", SubscribeForm.blank()))
                .andExpect(model().attributeExists("site", "theme", "meta"))
                .andExpect(model().attributeDoesNotExist("digest"));
    }

    @Test
    void 첫_화면_latest는_공개된_날의_탑10과_날짜_제목_주소다() throws Exception {
        DigestView digest = samples.digestFull();
        given(archive.home()).willReturn(Optional.of(home(digest)));

        MvcResult result = mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/home"))
                .andReturn();
        HomePreviewView latest =
                (HomePreviewView) result.getModelAndView().getModel().get("latest");
        assertThat(latest.board()).extracting(HomeRepoView::rank).containsExactly(1, 2, 3);
        assertThat(latest.more()).extracting(HomeRepoView::rank).containsExactly(4, 5, 6, 7, 8, 9, 10);
        assertThat(latest.dateLabel()).isEqualTo(digest.dateLabel());
        assertThat(latest.pageUrl()).isEqualTo(digest.pageUrl());
        verify(archive, times(1)).home();
    }

    @Test
    void 첫_화면_latest는_레포가_2개인_날이면_2개다() throws Exception {
        DigestView full = samples.digestFull();
        List<RepoCardView> two = full.newRepos().subList(0, 2);
        DigestView digest = new DigestView(
                full.date(),
                full.dateLabel(),
                full.shortDateLabel(),
                full.preview(),
                full.subject(),
                full.preheader(),
                two.size(),
                full.countLabel(),
                two,
                List.of(),
                full.emptyHandedFace(),
                full.archiveUrl(),
                full.pageUrl());
        given(archive.home()).willReturn(Optional.of(home(digest)));

        MvcResult result = mvc.perform(get("/")).andExpect(status().isOk()).andReturn();
        HomePreviewView latest =
                (HomePreviewView) result.getModelAndView().getModel().get("latest");
        assertThat(latest.board()).extracting(HomeRepoView::rank).containsExactly(1, 3);
        assertThat(latest.more()).isEmpty();
    }

    /** BE-104: 첫 화면 값은 core가 다 만들고 컨트롤러는 그대로 넘긴다. */
    @Test
    void 첫_화면_latest는_서비스가_만든_값_그대로다() throws Exception {
        HomePreviewView home = new HomeSamples("https://gitjoop.test").home("older");
        given(archive.home()).willReturn(Optional.ofNullable(home));

        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(model().attribute("latest", home));
    }

    @Test
    void 첫_화면_latest는_공개된_날이_없으면_null이고_200이다() throws Exception {
        given(archive.home()).willReturn(Optional.empty());

        MvcResult result = mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/home"))
                .andReturn();
        assertThat(result.getModelAndView().getModel()).containsKey("latest");
        assertThat(result.getModelAndView().getModel().get("latest")).isNull();
    }

    // ── GET /archive/dates (W8) ──────────────────────────────────────

    @Test
    void 아카이브_목록은_archive와_아카이브_제목을_넘긴다() throws Exception {
        ArchiveListView list = archives.archiveList();
        given(archive.archive(null)).willReturn(list);

        mvc.perform(get("/archive/dates"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/archive-list"))
                .andExpect(model().attribute("archive", list))
                .andExpect(model().attribute("meta", new PageMeta("날짜별 소개 · 깃줍", DEFAULT_DESCRIPTION, false)))
                .andExpect(model().attributeExists("site", "theme"));
    }

    @Test
    void 공개된_날이_없어도_아카이브_목록은_200이다() throws Exception {
        given(archive.archive(null)).willReturn(archives.archiveEmpty());

        mvc.perform(get("/archive/dates"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("archive", archives.archiveEmpty()));
    }

    /** BE-142 */
    @Test
    void 달을_고른_목록은_제목에_달이_있고_noindex가_아니다() throws Exception {
        ArchiveListView list = archives.archive("month");
        given(archive.archive("2026-10")).willReturn(list);

        mvc.perform(get("/archive/dates").param("month", "2026-10"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/archive-list"))
                .andExpect(model().attribute("archive", list))
                .andExpect(
                        model().attribute("meta", new PageMeta("2026년 10월 날짜별 소개 · 깃줍", DEFAULT_DESCRIPTION, false)));
    }

    /** BE-142 */
    @ParameterizedTest
    @ValueSource(strings = {"2026-08", "2026-13", "2026-1", "abc", " "})
    void 틀리거나_메일이_없는_달은_처음_화면_제목이고_noindex다(String month) throws Exception {
        ArchiveListView list = archives.archive("many-months");
        given(archive.archive(month)).willReturn(list);

        mvc.perform(get("/archive/dates").param("month", month))
                .andExpect(status().isOk())
                .andExpect(model().attribute("archive", list))
                .andExpect(model().attribute("meta", new PageMeta("날짜별 소개 · 깃줍", DEFAULT_DESCRIPTION, true)));
    }

    /** BE-142 */
    @Test
    void 빈_month는_처음_화면이고_noindex가_아니다() throws Exception {
        ArchiveListView list = archives.archive("many-months");
        given(archive.archive("")).willReturn(list);

        mvc.perform(get("/archive/dates?month="))
                .andExpect(status().isOk())
                .andExpect(model().attribute("archive", list))
                .andExpect(model().attribute("meta", new PageMeta("날짜별 소개 · 깃줍", DEFAULT_DESCRIPTION, false)));
    }

    /** BE-142: 02-architecture.md §6.3 "여러 번 오면 첫 값만 봅니다". */
    @Test
    void month가_여러_번_오면_첫_값만_보고_쉼표로_나누지_않는다() throws Exception {
        given(archive.archive("2026-10")).willReturn(archives.archive("month"));
        given(archive.archive("2026-10,2026-11")).willReturn(archives.archive("many-months"));

        mvc.perform(get("/archive/dates?month=2026-10&month=abc"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("archive", archives.archive("month")));
        mvc.perform(get("/archive/dates?month=2026-10,2026-11"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("archive", archives.archive("many-months")));
    }

    // ── GET /archive/{yyyy-MM-dd} (W9) ───────────────────────────────

    @Test
    void 공개된_날짜는_그날_digest와_날짜_제목_미리보기_설명을_넘긴다() throws Exception {
        DigestView digest = samples.digestFull();
        given(archive.digest(SampleCommon.DATE)).willReturn(Optional.of(digest));

        mvc.perform(get("/archive/2026-11-25"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/archive-detail"))
                .andExpect(model().attribute("digest", digest))
                .andExpect(model().attribute("meta", new PageMeta("11월 25일 (수) · 깃줍", digest.preheader(), false)))
                .andExpect(model().attributeExists("site", "theme"));
    }

    @Test
    void 공개되지_않은_날짜는_404와_error_404다() throws Exception {
        given(archive.digest(LocalDate.of(2026, 11, 26))).willReturn(Optional.empty());

        expectNotFoundPage(mvc.perform(get("/archive/2026-11-26").accept(MediaType.TEXT_HTML))
                .andReturn());
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "2026-1-5", "20261125", "2026-02-30", "2026-13-01", "2026-11-25x"})
    void 잘못된_날짜_형식은_조회하지_않고_404와_error_404다(String date) throws Exception {
        expectNotFoundPage(
                mvc.perform(get("/archive/" + date).accept(MediaType.TEXT_HTML)).andReturn());
        verify(archive, never()).digest(any());
    }

    // ── GET /repos/{owner}/{name} (W10) ──────────────────────────────

    @Test
    void 레포_상세는_repo와_이름_제목_한_줄_요약_설명을_넘긴다() throws Exception {
        RepoPageView repo = repoPages.repoPage("repo");
        String[] parts = repo.fullName().split("/", -1);
        given(archive.repoPage(parts[0], parts[1], null)).willReturn(Optional.of(repo));

        mvc.perform(get("/repos/" + repo.fullName()))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/repo"))
                .andExpect(model().attribute("repo", repo))
                .andExpect(model().attribute("meta", new PageMeta(repo.fullName() + " · 깃줍", repo.summary(), false)))
                .andExpect(model().attributeExists("site", "theme"));
    }

    @Test
    void 레포_설명이_없으면_메타_설명은_최근_전체_소개_oneLiner다() throws Exception {
        RepoPageView repo = repoPages.repoPage("repo-no-description");
        String[] parts = repo.fullName().split("/", -1);
        given(archive.repoPage(parts[0], parts[1], null)).willReturn(Optional.of(repo));

        mvc.perform(get("/repos/" + repo.fullName()))
                .andExpect(status().isOk())
                .andExpect(model().attribute(
                                "meta",
                                new PageMeta(
                                        repo.fullName() + " · 깃줍",
                                        repo.intro().card().oneLiner(),
                                        false)));
    }

    @Test
    void 전체_소개가_없는_레포는_설명이_기본값이다() throws Exception {
        RepoPageView repo = repoPages.repoPage("repo-short-only");
        String[] parts = repo.fullName().split("/", -1);
        given(archive.repoPage(parts[0], parts[1], null)).willReturn(Optional.of(repo));

        mvc.perform(get("/repos/" + repo.fullName()))
                .andExpect(status().isOk())
                .andExpect(
                        model().attribute("meta", new PageMeta(repo.fullName() + " · 깃줍", DEFAULT_DESCRIPTION, false)));
    }

    @Test
    void 점이_들어간_레포_이름도_그대로_서비스에_넘긴다() throws Exception {
        RepoPageView sample = repoPages.repoPage("repo-short-only");
        RepoPageView repo = new RepoPageView(
                "vercel/next.js",
                "vercel",
                "next.js",
                "https://github.com/vercel/next.js",
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                sample.info(),
                null,
                List.of(),
                sample.log(),
                List.of());
        given(archive.repoPage("vercel", "next.js", null)).willReturn(Optional.of(repo));

        mvc.perform(get("/repos/vercel/next.js"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("repo", repo))
                .andExpect(model().attribute("meta", new PageMeta("vercel/next.js · 깃줍", DEFAULT_DESCRIPTION, false)));
    }

    /** BE-119 (02 §6.1·§6.7): date는 엄격한 yyyy-MM-dd로 읽어 넘기고, 주소에 date가 있으면 noindex다. */
    @Test
    void 날짜가_있는_레포_상세는_그_날짜를_넘기고_noindex다() throws Exception {
        RepoPageView repo = repoPages.repoPage("repo-dated");
        given(archive.repoPage("acme", "turbo-lint", LocalDate.of(2026, 11, 20)))
                .willReturn(Optional.of(repo));

        mvc.perform(get("/repos/acme/turbo-lint?date=2026-11-20"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/repo"))
                .andExpect(model().attribute("repo", repo))
                .andExpect(model().attribute("meta", new PageMeta("acme/turbo-lint · 깃줍", repo.summary(), true)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-1-5", "abc", "", "2026-02-30", "20261120", "2026-11-20x"})
    void 틀린_날짜는_404가_아니라_날짜가_없는_것이고_noindex다(String date) throws Exception {
        RepoPageView repo = repoPages.repoPage("repo");
        given(archive.repoPage("acme", "turbo-lint", null)).willReturn(Optional.of(repo));

        mvc.perform(get("/repos/acme/turbo-lint").param("date", date))
                .andExpect(status().isOk())
                .andExpect(model().attribute("repo", repo))
                .andExpect(model().attribute("meta", new PageMeta("acme/turbo-lint · 깃줍", repo.summary(), true)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-11-20", "abc"})
    void 없는_레포는_날짜가_있어도_404다(String date) throws Exception {
        given(archive.repoPage(anyString(), anyString(), any())).willReturn(Optional.empty());

        expectNotFoundPage(
                mvc.perform(get("/repos/nobody/nothing").param("date", date).accept(MediaType.TEXT_HTML))
                        .andReturn());
    }

    @Test
    void 공개된_소개가_없는_레포는_404와_error_404다() throws Exception {
        given(archive.repoPage(anyString(), anyString(), any())).willReturn(Optional.empty());

        expectNotFoundPage(mvc.perform(get("/repos/nobody/nothing").accept(MediaType.TEXT_HTML))
                .andReturn());
    }

    // ── GET /privacy (W11) ───────────────────────────────────────────

    @Test
    void 처리방침은_200이고_수탁자와_연락처가_든_site가_있다() throws Exception {
        MvcResult result = mvc.perform(get("/privacy"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/privacy"))
                .andExpect(model().attribute("meta", new PageMeta("개인정보 처리방침 · 깃줍", DEFAULT_DESCRIPTION, false)))
                .andExpect(model().attributeExists("theme"))
                .andReturn();
        SiteView site = (SiteView) result.getModelAndView().getModel().get("site");
        assertThat(site.mailProcessor()).isEqualTo("Resend(Plus Five Five, Inc.)");
        assertThat(site.contact()).isEqualTo("hello@gitjoop.test");
    }

    // ── 공통 ─────────────────────────────────────────────────────────

    private static HomePreviewView home(DigestView digest) {
        return HomePreviews.of(digest, digest.date(), Map.of());
    }

    static void expectNotFoundPage(MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        assertThat(result.getModelAndView().getViewName()).isEqualTo("error/404");
        assertThat(result.getModelAndView().getModel())
                .containsKeys("site", "theme")
                .containsEntry("meta", new PageMeta("주울 게 없는 곳이에요 · 깃줍", DEFAULT_DESCRIPTION, false));
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_HTML_VALUE);
        content().string(Matchers.containsString("<html")).match(result);
    }
}
