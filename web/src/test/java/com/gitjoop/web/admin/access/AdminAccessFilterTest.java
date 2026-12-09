package com.gitjoop.web.admin.access;

import static com.gitjoop.web.admin.access.AdminRequests.ADMIN_PORT;
import static com.gitjoop.web.admin.access.AdminRequests.admin;
import static com.gitjoop.web.admin.access.AdminRequests.localPort;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.view.archive.ArchiveQueryService;
import com.gitjoop.web.WebSliceTest;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * BE-037 수용 기준(F-033, {@code 02-architecture.md} §6.5 "접속 제한")을 MockMvc로 확인한다. 실제 서버가 없으므로 관리 포트는
 * 설정값({@code gitjoop.admin.port}, 기본 9090)이고(요청 도우미는 {@link AdminRequests}), 요청이 들어온 포트는 {@link HttpServletRequest#getLocalPort()}
 * (MockMvc 기본 80 = 일반 포트)로 정한다. 관리 컨트롤러는 BE-041이 만들므로 이 테스트 전용 {@link ProbeController}
 * ({@code /admin/**} 전부)로 "컨트롤러가 불렸는지"를 센다.
 */
@WebSliceTest
@Import(AdminAccessFilterTest.ProbeController.class)
class AdminAccessFilterTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ProbeController probe;

    @Autowired
    ArchiveQueryService archive;

    @BeforeEach
    void clear() {
        probe.calls.clear();
    }

    // ── 일반 포트 ──────────────────────────────────────────────

    @Test
    void 일반_포트로_GET_admin은_404이고_컨트롤러가_불리지_않는다() throws Exception {
        mvc.perform(get("/admin").header(HttpHeaders.HOST, "localhost:8080")).andExpect(status().isNotFound());
        assertThat(probe.calls).isEmpty();
    }

    @Test
    void 일반_포트로_GET_admin_anything은_404이고_컨트롤러가_불리지_않는다() throws Exception {
        mvc.perform(get("/admin/anything").header(HttpHeaders.HOST, "localhost:8080"))
                .andExpect(status().isNotFound());
        assertThat(probe.calls).isEmpty();
    }

    @Test
    void 일반_포트로_POST_admin_batch는_404이고_컨트롤러가_불리지_않는다() throws Exception {
        mvc.perform(post("/admin/batch")
                        .param("date", "2026-12-01")
                        .header(HttpHeaders.HOST, "localhost:8080")
                        .header(HttpHeaders.ORIGIN, "http://localhost:8080"))
                .andExpect(status().isNotFound());
        assertThat(probe.calls).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin/", "/admin;x=1", "/admin;x=1/anything", "//admin/anything", "/%61dmin/anything"})
    void 일반_포트로_모양을_바꾼_관리_경로도_404다(String path) throws Exception {
        mvc.perform(get("/placeholder").with(rawUri(path)).header(HttpHeaders.HOST, "localhost:8080"))
                .andExpect(status().isNotFound());
        assertThat(probe.calls).isEmpty();
    }

    @Test
    void 일반_포트의_관리_경로_밖은_막지_않는다() throws Exception {
        mvc.perform(get("/privacy")).andExpect(status().isOk());
    }

    // ── 관리 포트: 포트와 경로 짝 ──────────────────────────────────

    @Test
    void 관리_포트로_GET_archive와_GET_루트는_404다() throws Exception {
        mvc.perform(admin(get("/archive"), "localhost:19090")).andExpect(status().isNotFound());
        mvc.perform(admin(get("/"), "localhost:19090")).andExpect(status().isNotFound());
        verifyNoInteractions(archive);
    }

    @Test
    void 관리_포트_Host_localhost_19090으로_GET_admin_경로는_200이다() throws Exception {
        mvc.perform(admin(get("/admin/probe"), "localhost:19090"))
                .andExpect(status().isOk())
                .andExpect(content().string("GET /admin/probe"));
        assertThat(probe.calls).containsExactly("GET /admin/probe");
    }

    @Test
    void 관리_포트로_온_겹친_슬래시_경로도_관리_경로로_보고_Host를_검사한다() throws Exception {
        mvc.perform(admin(get("/admin/probe"), "evil.example:9090").with(request -> {
                    request.setRequestURI("//admin//probe");
                    return request;
                }))
                .andExpect(status().isForbidden());
        assertThat(probe.calls).isEmpty();
    }

    // ── 관리 포트: Host 검사 ───────────────────────────────────────

    @Test
    void 관리_포트_Host가_evil_example이면_403이고_컨트롤러가_불리지_않는다() throws Exception {
        mvc.perform(admin(get("/admin/probe"), "evil.example:9090")).andExpect(status().isForbidden());
        assertThat(probe.calls).isEmpty();
    }

    @Test
    void 관리_포트_Host가_없으면_403이다() throws Exception {
        mvc.perform(get("/admin/probe").with(localPort(ADMIN_PORT))).andExpect(status().isForbidden());
        assertThat(probe.calls).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1:9090", "[::1]:9090", "localhost", "LOCALHOST:19090", "[::1]"})
    void 관리_포트_Host가_자기_자신이면_통과한다(String host) throws Exception {
        mvc.perform(admin(get("/admin/probe"), host)).andExpect(status().isOk());
        assertThat(probe.calls).containsExactly("GET /admin/probe");
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost.evil.example", "127.0.0.1.evil.example:9090", "[::2]:9090", "evil.example"})
    void 관리_포트_Host가_자기_자신을_닮은_다른_이름이면_403이다(String host) throws Exception {
        mvc.perform(admin(get("/admin/probe"), host)).andExpect(status().isForbidden());
        assertThat(probe.calls).isEmpty();
    }

    // ── 관리 포트: Origin 검사 ─────────────────────────────────────

    @Test
    void 관리_포트_POST에_Origin이_없으면_403이고_컨트롤러가_불리지_않는다() throws Exception {
        mvc.perform(admin(post("/admin/batch"), "localhost:19090")).andExpect(status().isForbidden());
        assertThat(probe.calls).isEmpty();
    }

    @Test
    void 관리_포트_POST의_Origin이_다른_사이트면_403이고_컨트롤러가_불리지_않는다() throws Exception {
        mvc.perform(admin(post("/admin/batch"), "localhost:19090").header(HttpHeaders.ORIGIN, "http://evil.example"))
                .andExpect(status().isForbidden());
        assertThat(probe.calls).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "http://localhost:9090", "https://localhost:19090", "http://localhost"})
    void 관리_포트_POST의_Origin이_scheme과_Host가_다르면_403이다(String origin) throws Exception {
        mvc.perform(admin(post("/admin/batch"), "localhost:19090").header(HttpHeaders.ORIGIN, origin))
                .andExpect(status().isForbidden());
        assertThat(probe.calls).isEmpty();
    }

    @Test
    void 관리_포트_POST의_Origin이_scheme_Host와_같으면_통과한다() throws Exception {
        mvc.perform(admin(post("/admin/probe"), "localhost:19090").header(HttpHeaders.ORIGIN, "http://localhost:19090"))
                .andExpect(status().isOk());
        assertThat(probe.calls).containsExactly("POST /admin/probe");
    }

    @Test
    void 관리_포트_GET은_Origin이_없어도_통과한다() throws Exception {
        mvc.perform(admin(get("/admin/probe"), "localhost:19090")).andExpect(status().isOk());
        assertThat(probe.calls).containsExactly("GET /admin/probe");
    }

    // ── 도우미 ────────────────────────────────────────────────

    /** 템플릿 인코딩을 거치지 않은 요청 경로 그대로(겹친 {@code /}, {@code %61} 같은 모양). */
    private static RequestPostProcessor rawUri(String path) {
        return request -> {
            request.setRequestURI(path);
            return request;
        };
    }

    /**
     * 테스트 전용 관리 경로 컨트롤러. 테스트 클래스 안에 있어 다른 테스트의 컴포넌트 스캔에는 잡히지 않고(Boot의
     * {@code TestTypeExcludeFilter}), 이 테스트만 {@code @Import}로 올린다. BE-041의 실제 경로가 더 구체적이라 겹치면 그쪽이 이기므로 통과 테스트는 실제 경로와 겹치지 않는 {@code /admin/probe}로 보낸다.
     */
    @RestController
    static class ProbeController {

        final List<String> calls = new ArrayList<>();

        @RequestMapping("/admin/**")
        String any(HttpServletRequest request) {
            String call = request.getMethod() + " " + request.getRequestURI();
            calls.add(call);
            return call;
        }
    }
}
