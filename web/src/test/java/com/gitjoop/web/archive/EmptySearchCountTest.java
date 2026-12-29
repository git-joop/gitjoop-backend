package com.gitjoop.web.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.archive.RepoArchiveQuery;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.sample.RepoArchiveSamples;
import com.gitjoop.web.WebSliceTest;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.util.UriComponentsBuilder;

/** BE-150 (F-061, 02-architecture.md §6.7 "결과 없는 검색 세기"): {@code find=1}은 세고 303, 그 밖은 화면이다. */
@WebSliceTest
@ExtendWith(OutputCaptureExtension.class)
class EmptySearchCountTest {

    static final String NONE = "%EC%97%86%EB%8A%94%EB%A7%90";

    @Autowired
    MockMvc mvc;

    @Autowired
    RepoArchiveQuery repoArchive;

    @Autowired
    DailyOpsStats opsStats;

    private ResultActions open(String encoded) throws Exception {
        return mvc.perform(get(URI.create(encoded)));
    }

    private void movesTo(String encoded, String location) throws Exception {
        open(encoded)
                .andExpect(status().isSeeOther())
                .andExpect(header().stringValues(HttpHeaders.LOCATION, location))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().string(""));
    }

    @Test
    void 결과_없는_검색은_한_번_세고_303이며_그_주소를_다시_열면_세지_않는다() throws Exception {
        given(repoArchive.nothingFound("없는말")).willReturn(true);
        given(repoArchive.archive(any(), any(), any(), any(), any()))
                .willReturn(new RepoArchiveSamples().repoArchive("empty-result"));

        movesTo("/archive?q=" + NONE + "&find=1", "/archive?q=" + NONE);
        verify(opsStats).emptySearchFound();
        verify(repoArchive, never()).archive(any(), any(), any(), any(), any());

        open("/archive?q=" + NONE).andExpect(status().isOk());
        verify(opsStats).emptySearchFound();
        verify(repoArchive).nothingFound("없는말");
    }

    @Test
    void 세지_않는_검색도_303이다() throws Exception {
        movesTo("/archive?q=pdf&find=1", "/archive?q=pdf");
        movesTo("/archive?find=1", "/archive");
        movesTo("/archive?q=&find=1", "/archive");
        movesTo("/archive?q=%20%20&find=1", "/archive?q=%20%20");

        verifyNoInteractions(opsStats);
    }

    @Test
    void JS를_끈_폼이_보내는_주소는_빈_값과_find만_빠진다() throws Exception {
        movesTo("/archive?q=pdf&find=1&cat=&lang=&sort=", "/archive?q=pdf");
        movesTo("/archive?q=pdf&find=1&cat=docs&lang=&sort=recent", "/archive?q=pdf&cat=docs&sort=recent");
        movesTo("/archive?q=a%20b&find=1&cat=&lang=C%2B%2B&sort=", "/archive?q=a%20b&lang=C%2B%2B");
    }

    @Test
    void 모든_매개변수의_값이_그대로_남고_모르는_매개변수는_없다() throws Exception {
        String location =
                open("/archive?find=1&q=%EC%82%AC%EC%A7%84%20%26%20%23%25%3D%2B&cat=x&lang=C%23&sort=y&page=-2&z=1")
                        .andExpect(status().isSeeOther())
                        .andReturn()
                        .getResponse()
                        .getHeader(HttpHeaders.LOCATION);

        assertThat(location)
                .isNotNull()
                .isEqualTo("/archive?q=%EC%82%AC%EC%A7%84%20%26%20%23%25%3D%2B&cat=x&lang=C%23&sort=y&page=-2");
        assertThat(UriComponentsBuilder.fromUriString(location)
                        .build()
                        .getQueryParams()
                        .keySet())
                .containsExactly("q", "cat", "lang", "sort", "page");
        verify(repoArchive).nothingFound("사진 & #%=+");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"", "&find", "&find=", "&find=0", "&find=2", "&find=01", "&find=true", "&find=1%20", "&FIND=1"})
    void find가_없거나_1이_아니면_200이고_세지_않는다(String find) throws Exception {
        given(repoArchive.archive(any(), any(), any(), any(), any()))
                .willReturn(new RepoArchiveSamples().repoArchive("empty-result"));

        open("/archive?q=" + NONE + find).andExpect(status().isOk());

        verify(repoArchive, never()).nothingFound(any());
        verifyNoInteractions(opsStats);
    }

    @Test
    void 찾거나_세다가_예외가_나도_303이고_로그에_검색어가_없다(CapturedOutput output) throws Exception {
        given(repoArchive.nothingFound("비밀검색어"))
                .willThrow(new DataIntegrityViolationException("q=비밀검색어", new IllegalStateException("비밀검색어")));
        String q = "%EB%B9%84%EB%B0%80%EA%B2%80%EC%83%89%EC%96%B4";
        movesTo("/archive?q=" + q + "&find=1", "/archive?q=" + q);

        given(repoArchive.nothingFound("없는말")).willReturn(true);
        willThrow(new IllegalStateException("없는말")).given(opsStats).emptySearchFound();
        movesTo("/archive?q=" + NONE + "&find=1", "/archive?q=" + NONE);

        assertThat(output.getAll())
                .contains("결과 없는 검색을 세지 못함: DataIntegrityViolationException ← IllegalStateException")
                .contains("결과 없는 검색을 세지 못함: IllegalStateException")
                .doesNotContain("비밀검색어", "없는말", q, NONE);
    }
}
