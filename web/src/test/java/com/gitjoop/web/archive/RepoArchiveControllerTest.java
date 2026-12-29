package com.gitjoop.web.archive;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.archive.RepoArchiveQuery;
import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.RepoArchiveSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.OptionView;
import com.gitjoop.core.view.PageLinkView;
import com.gitjoop.core.view.PagerView;
import com.gitjoop.core.view.RepoArchiveView;
import com.gitjoop.web.WebSliceTest;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * BE-071 수용 기준 (02-architecture.md §6.1·§6.2·§6.7).
 * <ul>
 *   <li>{@code GET /archive/dates}가 기존 W8 목록을 내고, {@code GET /archive}가 W13 모델로 200이다.</li>
 *   <li>이전 링크({@code /archive/{date}}, {@code /repos/{o}/{n}})가 그대로 열린다.</li>
 *   <li>W13 제목은 {@code 한국어로 읽는 GitHub 저장소 모음 · 깃줍}, W8 제목은 {@code 날짜별 GitHub 트렌딩 소개 · 깃줍}이고 {@code q}가 있을 때만 {@code noindex}다.</li>
 * </ul>
 */
@WebSliceTest
class RepoArchiveControllerTest {

    static final String DESCRIPTION = "깃줍이 GitHub 탑10에서 주운 저장소를 한국어 설명과 함께 모아 뒀어요. 이름이나 하는 일로 찾아보세요.";
    static final String TITLE = "한국어로 읽는 GitHub 저장소 모음";
    static final String ARCHIVE = "https://gitjoop.test/archive";

    @Autowired
    MockMvc mvc;

    @Autowired
    RepoArchiveQuery repoArchive;

    @Autowired
    ArchiveQueryService archive;

    final RepoArchiveSamples samples = new RepoArchiveSamples();
    final ArchiveSamples archives = new ArchiveSamples("https://gitjoop.test");
    final DigestSamples digests = new DigestSamples("https://gitjoop.test");

    @Test
    void 레포_아카이브는_W13_모델과_제목을_넘기고_매개변수를_그대로_조회에_넘긴다() throws Exception {
        RepoArchiveView repos = samples.repoArchive("repos");
        given(repoArchive.archive(any(), any(), any(), any(), any())).willReturn(repos);

        mvc.perform(get("/archive").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/repo-archive"))
                .andExpect(model().attribute("repoArchive", repos))
                .andExpect(model().attribute("meta", ArchiveControllerTest.meta(TITLE, DESCRIPTION, false, ARCHIVE)))
                .andExpect(model().attributeExists("site", "theme"));
        verify(repoArchive).archive(null, null, null, null, null);

        mvc.perform(get("/archive")
                        .param("cat", "docs")
                        .param("lang", "Go")
                        .param("sort", "stars")
                        .param("page", "x"))
                .andExpect(status().isOk());
        verify(repoArchive).archive(null, "docs", "Go", "stars", "x");
    }

    @Test
    void 검색어가_있을_때만_noindex다() throws Exception {
        RepoArchiveView search = samples.repoArchive("search");
        given(repoArchive.archive(any(), any(), any(), any(), any())).willReturn(search);

        mvc.perform(get("/archive").param("q", "사진 백업"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("meta", ArchiveControllerTest.meta(TITLE, DESCRIPTION, true, null)));
        verify(repoArchive).archive("사진 백업", null, null, null, null);

        given(repoArchive.archive(any(), any(), any(), any(), any())).willReturn(samples.repoArchive("no-description"));
        mvc.perform(get("/archive").param("q", "   ").param("sort", "stars"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("meta", ArchiveControllerTest.meta(TITLE, DESCRIPTION, false, ARCHIVE)));
    }

    /** BE-155 (02 §6.1): 기준 주소는 화면 값의 지금 쪽으로 만들고, 거르거나 정렬을 바꾸면 쪽과 상관없이 /archive다. */
    @ParameterizedTest(name = "분류=[{0}] 언어=[{1}] 정렬=[{2}] 지금 쪽={3} → {4}")
    @CsvSource({
        "'',   '', '',    1, ''",
        "'',   '', '',    2, ?page=2",
        "'',   '', '',    3, ?page=3",
        "docs, '', '',    2, ''",
        "'',   Go, '',    2, ''",
        "'',   '', stars, 2, ''",
        "docs, Go, name,  3, ''"
    })
    void 기준_주소는_거르지_않은_기본_정렬에서만_지금_쪽을_담는다(String category, String language, String sort, int current, String expected)
            throws Exception {
        given(repoArchive.archive(any(), any(), any(), any(), any()))
                .willReturn(listAt(category, language, sort, current));

        mvc.perform(get("/archive").param("page", "99").param("utm_source", "x"))
                .andExpect(status().isOk())
                .andExpect(model().attribute(
                                "meta", ArchiveControllerTest.meta(TITLE, DESCRIPTION, false, ARCHIVE + expected)));
    }

    private RepoArchiveView listAt(String category, String language, String sort, int current) {
        RepoArchiveView v = samples.repoArchive("repos");
        List<PageLinkView> pages = IntStream.rangeClosed(1, 3)
                .mapToObj(n ->
                        new PageLinkView(Integer.toString(n), n == 1 ? "/archive" : "/archive?page=" + n, n == current))
                .toList();
        return new RepoArchiveView(
                v.countLabel(),
                "",
                language,
                sort.isEmpty() ? "recent" : sort,
                category,
                v.categories(),
                v.languages(),
                List.of(
                        new OptionView("", "최근 소개순", sort.isEmpty()),
                        new OptionView("stars", "별 많은 순", sort.equals("stars")),
                        new OptionView("name", "이름순", sort.equals("name"))),
                v.rows(),
                new PagerView(null, null, pages),
                v.empty(),
                v.archiveEmpty(),
                v.datesUrl());
    }

    @Test
    void 아카이브가_비거나_결과가_없어도_200이다() throws Exception {
        for (String scenario : RepoArchiveSamples.SCENARIOS) {
            given(repoArchive.archive(any(), any(), any(), any(), any())).willReturn(samples.repoArchive(scenario));
            mvc.perform(get("/archive"))
                    .andExpect(status().isOk())
                    .andExpect(model().attribute("repoArchive", samples.repoArchive(scenario)));
        }
    }

    @Test
    void 날짜별_소개는_archive_dates에서_기존_W8_모델을_낸다() throws Exception {
        given(archive.archive(null)).willReturn(archives.archiveList());

        mvc.perform(get("/archive/dates"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/archive-list"))
                .andExpect(model().attribute("archive", archives.archiveList()))
                .andExpect(model().attribute(
                                "meta",
                                ArchiveControllerTest.meta(
                                        "날짜별 GitHub 트렌딩 소개",
                                        ArchiveControllerTest.DATES_DESCRIPTION,
                                        false,
                                        "https://gitjoop.test/archive/dates")));
    }

    @Test
    void 이전_링크_날짜별_상세와_레포_상세가_그대로_열린다() throws Exception {
        given(archive.digest(any())).willReturn(Optional.of(digests.digestFull()));
        given(archive.repoPage(anyString(), anyString(), any()))
                .willReturn(Optional.of(new RepoPageSamples("https://gitjoop.test").repoPage("repo")));

        mvc.perform(get("/archive/2026-11-25"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/archive-detail"));
        mvc.perform(get("/repos/browser-use/browser-use"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/repo"));
    }
}
