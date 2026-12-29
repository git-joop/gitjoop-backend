package com.gitjoop.web.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.web.WebSliceTest;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * BE-011 수용 기준: 없는 주소는 404 + {@code error/404} HTML(JSON 아님), 처리되지 않은 예외는 500 + {@code error/500}.
 *
 * <p>MockMvc는 서블릿 컨테이너의 오류 디스패치를 하지 않으므로, 첫 요청의 결과(상태 코드·예외)를 확인한 뒤
 * 컨테이너가 하는 것처럼 오류 속성을 붙여 {@code /error}로 다시 보낸다. 실제 서버로 확인하는 테스트는
 * {@link ErrorPageServerTest}다.
 */
@WebSliceTest
class ErrorPageControllerTest {

    static final String DEFAULT_DESCRIPTION = "GitHub 탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 매일 아침 8시에 메일로 보내 드려요.";
    static final PageMeta NOT_FOUND_META =
            new PageMeta("주울 게 없는 곳이에요 · 깃줍", "주울 게 없는 곳이에요", DEFAULT_DESCRIPTION, false, null);
    static final PageMeta SERVER_ERROR_META =
            new PageMeta("잠시 문제가 생겼어요 · 깃줍", "잠시 문제가 생겼어요", DEFAULT_DESCRIPTION, false, null);

    @Autowired
    MockMvc mvc;

    @Autowired
    ArchiveQueryService archive;

    @Test
    void 없는_주소는_404이고_오류_경로가_error_404_HTML을_그린다() throws Exception {
        MvcResult first =
                mvc.perform(get("/no-such-page").accept(MediaType.TEXT_HTML)).andReturn();
        assertThat(first.getResponse().getStatus()).isEqualTo(404);

        MvcResult error = mvc.perform(errorDispatch(404, "/no-such-page", null)).andReturn();
        expectPage(error, 404, "error/404", NOT_FOUND_META);
    }

    @ParameterizedTest
    @ValueSource(strings = {"*/*", MediaType.APPLICATION_JSON_VALUE})
    void Accept가_HTML이_아니어도_오류_화면은_JSON이_아니다(String accept) throws Exception {
        MvcResult error = mvc.perform(
                        errorDispatch(404, "/no-such-page", null).header("Accept", accept + ", text/html;q=0.1"))
                .andReturn();
        expectPage(error, 404, "error/404", NOT_FOUND_META);
    }

    @Test
    void 처리되지_않은_예외는_컨테이너로_올라가고_오류_경로가_500과_error_500을_그린다() throws Exception {
        IllegalStateException boom = new IllegalStateException("DB down");
        given(archive.archive(null)).willThrow(boom);

        assertThatThrownBy(() -> mvc.perform(get("/archive/dates").accept(MediaType.TEXT_HTML)))
                .hasRootCause(boom);

        MvcResult error =
                mvc.perform(errorDispatch(500, "/archive/dates", boom)).andReturn();
        expectPage(error, 500, "error/500", SERVER_ERROR_META);
    }

    @Test
    void 지원하지_않는_메서드는_상태_코드를_유지한_error_404다() throws Exception {
        MvcResult first =
                mvc.perform(post("/archive").accept(MediaType.TEXT_HTML)).andReturn();
        assertThat(first.getResponse().getStatus()).isEqualTo(405);

        MvcResult error = mvc.perform(errorDispatch(405, "/archive", null)).andReturn();
        expectPage(error, 405, "error/404", NOT_FOUND_META);
    }

    @Test
    void 그_밖의_4xx도_상태_코드를_유지한_error_404다() throws Exception {
        MvcResult error = mvc.perform(errorDispatch(400, "/archive", null)).andReturn();
        expectPage(error, 400, "error/404", NOT_FOUND_META);
    }

    @Test
    void 오류_경로를_직접_열면_404다() throws Exception {
        MvcResult result =
                mvc.perform(get("/error").accept(MediaType.TEXT_HTML)).andReturn();
        expectPage(result, 404, "error/404", NOT_FOUND_META);
    }

    static MockHttpServletRequestBuilder errorDispatch(int status, String uri, Throwable exception) {
        MockHttpServletRequestBuilder builder = get("/error")
                .accept(MediaType.TEXT_HTML)
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, status)
                .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, uri)
                .with(request -> {
                    request.setDispatcherType(DispatcherType.ERROR);
                    return request;
                });
        if (exception != null) {
            builder.requestAttr(RequestDispatcher.ERROR_EXCEPTION, exception);
        }
        return builder;
    }

    static void expectPage(MvcResult result, int status, String template, PageMeta meta) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(status);
        assertThat(result.getModelAndView().getViewName()).isEqualTo(template);
        assertThat(result.getModelAndView().getModel())
                .containsKeys("site", "theme")
                .containsEntry("meta", meta);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_HTML_VALUE);
        assertThat(result.getResponse().getContentAsString()).contains("<html").doesNotStartWith("{");
    }

    @Test
    void 모르는_상태_코드는_500으로_본다() throws Exception {
        MvcResult error = mvc.perform(errorDispatch(599, "/archive", null)).andReturn();
        expectPage(error, 500, "error/500", SERVER_ERROR_META);
    }

    @Test
    void 상태_코드_없이_예외만_있으면_500으로_본다() throws Exception {
        IllegalStateException boom = new IllegalStateException("DB down");
        MvcResult error = mvc.perform(
                        get("/error").accept(MediaType.TEXT_HTML).requestAttr(RequestDispatcher.ERROR_EXCEPTION, boom))
                .andReturn();
        expectPage(error, 500, "error/500", SERVER_ERROR_META);
    }
}
