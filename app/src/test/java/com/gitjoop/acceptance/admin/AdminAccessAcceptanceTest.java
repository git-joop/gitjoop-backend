package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-012: F-033 관리 페이지 접속 제한, F-034 실행 환경 표시.
 */
class AdminAccessAcceptanceTest extends AdminAcceptanceSupport {

    private static final LocalDate YESTERDAY = LocalDate.of(2026, 11, 24);

    // ── F-033 ────────────────────────────────────────────────

    @Test
    @DisplayName("F-033: 일반 포트로 /admin·/admin/** 를 요청하면 404다")
    void adminPathOnNormalPortIs404() throws Exception {
        for (String path : new String[] {"/admin", "/admin/settings", "/admin/runs/2026-11-24"}) {
            MvcResult result =
                    mvc.perform(get(path).header(HttpHeaders.HOST, "localhost")).andReturn();
            assertThat(result.getResponse().getStatus()).as(path).isEqualTo(404);
        }
        // 일반 포트로 온 배치 실행 POST도 404이고 배치가 돌지 않는다
        MvcResult post = mvc.perform(post("/admin/batch")
                        .param("date", YESTERDAY.toString())
                        .header(HttpHeaders.HOST, "localhost")
                        .header(HttpHeaders.ORIGIN, "http://localhost"))
                .andReturn();
        assertThat(post.getResponse().getStatus()).isEqualTo(404);
        assertThat(runRows(YESTERDAY)).isZero();
        assertThat(trending.calls()).isZero();
    }

    @Test
    @DisplayName("F-033: 같은 요청을 관리 포트·Host: localhost로 보내면 열린다 (대조군)")
    void adminPathOnAdminPortIs200() throws Exception {
        assertThat(adminGet("/admin").status()).isEqualTo(200);
        assertThat(adminGet("/admin/settings").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("F-033: 관리 포트 POST에 다른 사이트 Origin이면 403이고 배치가 돌지 않는다(그날 daily_run 행 없음)")
    void crossSiteOriginPostIs403() throws Exception {
        givenNormalDay();

        Page page = adminPostWithOrigin("/admin/batch", "https://evil.example", "date", YESTERDAY.toString());

        assertThat(page.status()).isEqualTo(403);
        assertThat(runRows(YESTERDAY)).as("그날 daily_run 행 없음").isZero();
        assertThat(trending.calls()).as("수집이 불리지 않음").isZero();
        assertThat(mailSender.sent()).isEmpty();
    }

    @Test
    @DisplayName("F-033: 관리 포트 POST에 Origin이 없어도 403이고 배치가 돌지 않는다")
    void missingOriginPostIs403() throws Exception {
        givenNormalDay();

        MvcResult result = mvc.perform(post("/admin/batch")
                        .param("date", YESTERDAY.toString())
                        .with(onAdminPort())
                        .header(HttpHeaders.HOST, adminHost()))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        assertThat(runRows(YESTERDAY)).isZero();
    }

    @Test
    @DisplayName("F-033: 관리 포트로 온 요청의 Host가 localhost가 아니면 403이다 (DNS 리바인딩)")
    void foreignHostIs403() throws Exception {
        MvcResult result = mvc.perform(
                        get("/admin").with(onAdminPort()).header(HttpHeaders.HOST, "evil.example:" + adminPort()))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    // ── F-034 ────────────────────────────────────────────────

    @Test
    @DisplayName("F-034: 관리 화면 HTML 맨 위에 \"운영 · 깃줍 관리\"와 운영 전용 클래스가 있다 (A1·A2·A5)")
    void productionBandOnTop() throws Exception {
        for (String path : new String[] {"/admin", "/admin/runs/2026-11-24", "/admin/settings"}) {
            Page page = adminGet(path);
            assertThat(page.status()).as(path).isEqualTo(200);
            assertProductionBandOnTop(path, page.html());
        }
    }

    /** {@code <body>} 바로 다음 머리의 첫 요소가 운영 띠이고, 본문({@code <main>})보다 앞이다. */
    static void assertProductionBandOnTop(String path, String html) {
        int body = html.indexOf("<body");
        int band = html.lastIndexOf("<div", html.indexOf("class=\"env-band"));
        int main = html.indexOf("<main");
        assertThat(body).as("%s <body>", path).isGreaterThanOrEqualTo(0);
        assertThat(band).as("%s 실행 환경 띠가 있다", path).isGreaterThan(body);
        assertThat(band).as("%s 띠가 본문보다 위", path).isLessThan(main);
        String between = html.substring(html.indexOf('>', body) + 1, band);
        assertThat(between.replaceAll("<header[^>]*>", "").strip())
                .as("%s <body> 다음 첫 요소가 띠 (머리 <header> 안)", path)
                .isEmpty();
        String bandTag = html.substring(band, html.indexOf("</div>", band));
        assertThat(bandTag).as(path).contains("env-band--production").contains("운영 · 깃줍 관리");
        assertThat(bandTag).doesNotContain("env-band--development", "env-band--local");
    }
}
