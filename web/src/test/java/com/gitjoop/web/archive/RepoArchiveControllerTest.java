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
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.RepoArchiveView;
import com.gitjoop.web.WebSliceTest;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * BE-071 수용 기준 (02-architecture.md §6.1·§6.2·§6.7).
 * <ul>
 *   <li>{@code GET /archive/dates}가 기존 W8 목록을 내고, {@code GET /archive}가 W13 모델로 200이다.</li>
 *   <li>이전 링크({@code /archive/{date}}, {@code /repos/{o}/{n}})가 그대로 열린다.</li>
 *   <li>W13 제목은 {@code 레포 아카이브 · 깃줍}, W8 제목은 {@code 날짜별 소개 · 깃줍}이고 {@code q}가 있을 때만 {@code noindex}다.</li>
 * </ul>
 */
@WebSliceTest
class RepoArchiveControllerTest {

    static final String DEFAULT_DESCRIPTION = "GitHub Trending을 매일 한국어로 정리해 메일로 보내 드려요.";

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
                .andExpect(model().attribute("meta", new PageMeta("저장소 아카이브 · 깃줍", DEFAULT_DESCRIPTION, false)))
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
                .andExpect(model().attribute("meta", new PageMeta("저장소 아카이브 · 깃줍", DEFAULT_DESCRIPTION, true)));
        verify(repoArchive).archive("사진 백업", null, null, null, null);

        given(repoArchive.archive(any(), any(), any(), any(), any())).willReturn(samples.repoArchive("no-description"));
        mvc.perform(get("/archive").param("q", "   ").param("sort", "stars"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("meta", new PageMeta("저장소 아카이브 · 깃줍", DEFAULT_DESCRIPTION, false)));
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
                .andExpect(model().attribute("meta", new PageMeta("날짜별 소개 · 깃줍", DEFAULT_DESCRIPTION, false)));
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
