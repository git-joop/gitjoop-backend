package com.gitjoop.web.pages;

import static com.gitjoop.web.admin.access.AdminRequests.admin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.view.admin.AdminAnalysisInputView;
import com.gitjoop.core.view.admin.AdminConfirmView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminRunRowView;
import com.gitjoop.core.view.admin.AdminSecretView;
import com.gitjoop.core.view.admin.AdminSettingsView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-006 수용 기준: 관리 화면 템플릿(04-ui-design.md §11)과 admin.css. */
@WebSliceTest
class AdminPagesTest {

    static final Path ADMIN_CSS = Path.of("src/main/resources/static/admin/admin.css");
    static final Path ADMIN_TEMPLATES = Path.of("src/main/resources/templates/admin");
    static final String REFRESH = "<meta http-equiv=\"refresh\" content=\"10\">";

    @Autowired
    MockMvc mvc;

    final AdminSamples samples = new AdminSamples("https://gitjoop.test");

    String render(String page, String scenario, String... params) throws Exception {
        var request = get(AdminPageProbeController.PATH + page).param("scenario", scenario);
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    /** §10.2 관리 화면 시나리오 전부. */
    static Stream<Arguments> 모든_화면() {
        return Stream.of(
                Arguments.of("runs", "list"),
                Arguments.of("runs", "list-production"),
                Arguments.of("runs", "empty"),
                Arguments.of("run", "sent"),
                Arguments.of("run", "failed"),
                Arguments.of("run", "running"),
                Arguments.of("run", "none"),
                Arguments.of("input", "default"),
                Arguments.of("input", "none"),
                Arguments.of("settings", "production"),
                Arguments.of("settings", "development"),
                Arguments.of("confirm", "default"));
    }

    // ── 공통 머리: 실행 환경 띠 (§11.1) ──────────────────────────

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("모든_화면")
    void 모든_관리_화면_맨_위에_실행_환경_띠가_있고_시나리오의_환경_클래스가_붙는다(String page, String scenario) throws Exception {
        String html = render(page, scenario);
        String body = html.substring(html.indexOf("<body"));
        Matcher band = Pattern.compile("<div class=\"env-band ([^\"]+)\">([^<]*)</div>")
                .matcher(body);
        assertThat(band.find()).isTrue();
        // body 바로 아래 첫 요소(머리)의 첫 요소가 띠다
        assertThat(body.substring(0, band.start()).replaceAll("\\s", ""))
                .isEqualTo("<bodyclass=\"admin\"><headerclass=\"admin-top\">");
        assertThat(count(html, "class=\"env-band")).isEqualTo(1);

        RunEnvironment env = header(page, scenario);
        assertThat(band.group(2)).isEqualTo(env.label() + " · 깃줍 관리");
        assertThat(band.group(1)).isEqualTo(bandClass(env));
        // 공개 화면의 머리·꼬리 조각과 site.css는 쓰지 않고 /admin/admin.css만 받는다 (04 §11)
        assertThat(html)
                .contains("<link rel=\"stylesheet\" href=\"/admin/admin.css\">")
                .doesNotContain("site.css", "/fonts/", "site-header", "site-footer", "<script");
        // 메뉴
        assertThat(html)
                .contains(
                        "<a href=\"/admin\">운영 현황</a>",
                        "<a href=\"/admin/runs\">날짜별 상태</a>",
                        "<a href=\"/admin/settings\">설정 확인</a>");
        // meta: 모델 값 그대로 (noindex)
        assertThat(html)
                .contains("<title>" + page + " · 관리 · 깃줍</title>", "<meta name=\"robots\" content=\"noindex\">");
    }

    @ParameterizedTest
    @EnumSource(RunEnvironment.class)
    void 실행_환경마다_띠_글자와_클래스가_다르고_운영만_운영_전용_클래스다(RunEnvironment env) throws Exception {
        for (String[] p : new String[][] {
            {"runs", "list"}, {"run", "sent"}, {"input", "default"}, {"settings", "development"}, {"confirm", "default"}
        }) {
            String html = render(p[0], p[1], "env", env.name());
            assertThat(html)
                    .contains("<div class=\"env-band " + bandClass(env) + "\">" + env.label() + " · 깃줍 관리</div>");
            assertThat(html.contains("env-band--production")).isEqualTo(env == RunEnvironment.PRODUCTION);
        }
    }

    static String bandClass(RunEnvironment env) {
        return switch (env) {
            case PRODUCTION -> "env-band--production";
            case DEVELOPMENT -> "env-band--development";
            case LOCAL -> "env-band--local";
        };
    }

    RunEnvironment header(String page, String scenario) {
        return switch (page) {
            case "runs" -> samples.adminRuns(scenario).admin().environment();
            case "run" -> samples.adminRun(scenario).admin().environment();
            case "input" -> samples.adminInput(scenario).admin().environment();
            case "settings" -> samples.adminSettings(scenario).admin().environment();
            default -> samples.adminConfirm(scenario).admin().environment();
        };
    }

    /** 관리 화면을 그려 그 페이지가 부르는 스타일시트를 이은 CSS (06 §6-2). 관리 자원은 관리 포트에서 받는다. */
    String renderedAdminCss() throws Exception {
        return RenderedCss.linked(mvc, render("runs", "list"), r -> admin(r, "localhost:19090"));
    }

    /** 렌더링한 CSS에서 {@code selector}의 {@code property} 값을 {@code var()}까지 푼 것. */
    static String resolved(String css, String selector, String property) {
        return RenderedCss.resolve(RenderedCss.declaration(css, selector, property), RenderedCss.rootVariables(css));
    }

    @Test
    void admin_css의_띠_배경은_운영_빨강_개발_파랑_로컬_회색이고_흰_글자와_명암비가_4_5_이상이다() throws Exception {
        String css = renderedAdminCss();
        assertThat(resolved(css, ".env-band", "color")).isEqualTo("#ffffff");
        assertThat(resolved(css, ".env-band--production", "background")).isEqualTo("#b91c1c");
        assertThat(resolved(css, ".env-band--development", "background")).isEqualTo("#1d4ed8");
        assertThat(resolved(css, ".env-band--local", "background")).isEqualTo("#4b5563");
        for (String bg : List.of("#b91c1c", "#1d4ed8", "#4b5563")) {
            assertThat(contrast("#ffffff", bg)).as(bg).isGreaterThanOrEqualTo(4.5);
        }
        // 운영 띠는 다른 둘보다 높다 (최소 48px, 나머지 32px)
        assertThat(resolved(css, ".env-band", "min-height")).isEqualTo("32px");
        assertThat(resolved(css, ".env-band--production", "min-height")).isEqualTo("48px");
    }

    @Test
    void admin_css는_관리_포트의_관리_경로에서_받고_바깥_자원을_부르지_않는다() throws Exception {
        String served = mvc.perform(admin(get("/admin/admin.css"), "localhost:19090"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(served).isEqualTo(Files.readString(ADMIN_CSS));
        String css = adminCss();
        assertThat(css).doesNotContainPattern("(?i)url\\(|@import|@font-face");
    }

    // ── 안내 줄 ────────────────────────────────────────────

    @ParameterizedTest
    @EnumSource(AdminNotice.class)
    void notice가_있으면_label이_나오고_success에_따라_클래스가_다르다(AdminNotice notice) throws Exception {
        String html = render("runs", "list", "notice", notice.name());
        String cls = notice.success() ? "notice--success" : "notice--warning";
        assertThat(html).contains("<p class=\"notice " + cls + "\">" + esc(notice.label()) + "</p>");
        assertThat(count(html, "class=\"notice ")).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("모든_화면")
    void notice가_없으면_안내_줄이_없다(String page, String scenario) throws Exception {
        assertThat(render(page, scenario, "notice", "none")).doesNotContain("class=\"notice");
    }

    @Test
    void 안내_줄은_success와_실패_색이_admin_css에_있다() throws Exception {
        String css = renderedAdminCss();
        assertThat(resolved(css, ".notice--success", "background")).isNotBlank();
        assertThat(resolved(css, ".notice--warning", "background"))
                .isNotBlank()
                .isNotEqualTo(resolved(css, ".notice--success", "background"));
    }

    @Test
    void admin_css는_시스템_글꼴과_최소_폭_960px이고_표는_가로_스크롤을_허용한다() throws Exception {
        String css = renderedAdminCss();
        assertThat(RenderedCss.declaration(css, "body.admin", "min-width")).isEqualTo("960px");
        assertThat(RenderedCss.declaration(css, "body.admin", "font-family")).startsWith("system-ui,");
        assertThat(RenderedCss.declaration(css, ".table-wrap", "overflow-x")).isEqualTo("auto");
        for (String[] page : new String[][] {{"runs", "list"}, {"run", "sent"}}) {
            Document html = Jsoup.parse(render(page[0], page[1]));
            assertThat(html.select("table"))
                    .as(page[0])
                    .isNotEmpty()
                    .allSatisfy(table -> assertThat(
                                    table.parent() != null && table.parent().hasClass("table-wrap"))
                            .as(table.className())
                            .isTrue());
        }
    }

    @Test
    void A1_행과_A2_요약은_날짜_칸을_뺀_같은_칸을_쓴다() throws Exception {
        List<String> a1 = Jsoup.parse(render("runs", "list"))
                .select("table.runs thead th")
                .eachText();
        List<String> a2 = Jsoup.parse(render("run", "sent"))
                .select("table.summary thead th")
                .eachText();
        assertThat(a1.getFirst()).isEqualTo("날짜");
        assertThat(a1.subList(1, a1.size())).isEqualTo(a2);
        assertThat(Jsoup.parse(render("runs", "list"))
                        .select("table.runs tbody tr")
                        .first()
                        .select("> td")
                        .size())
                .isEqualTo(a1.size());
        assertThat(Jsoup.parse(render("run", "sent"))
                        .select("table.summary tbody tr")
                        .first()
                        .select("> td")
                        .size())
                .isEqualTo(a2.size());
    }

    // ── A1 날짜별 상태 ─────────────────────────────────────────

    @Test
    void A1_실행_폼은_오늘_날짜가_값과_최댓값이고_POST_admin_batch다() throws Exception {
        String html = render("runs", "list");
        AdminRunListView runs = samples.adminRuns("list").model();
        assertThat(html).contains("<form class=\"batch-form\" method=\"post\" action=\"/admin/batch\">");
        assertThat(html)
                .contains("<input type=\"date\" name=\"date\" required value=\"" + runs.todayValue() + "\" max=\""
                        + runs.todayValue() + "\">");
        assertThat(html).contains("<button type=\"submit\">배치 실행</button>");
        assertThat(html)
                .contains("수집 실패·수집 놓침·발송 놓침인 날도 다시 실행할 수 있어요. Trending은 실행하는 지금의 목록이 "
                        + "고른 날짜로 저장되고, 07:50 마감 없이 분석해요. 오늘 날짜를 05:00 전에 끝까지 돌리면 그날 정기 배치는 돌지 않아요.");
    }

    @Test
    void A1_행마다_11_2의_칸이_나오고_날짜가_row_url_링크다() throws Exception {
        String html = render("runs", "list");
        List<AdminRunRowView> rows = samples.adminRuns("list").model().rows();
        List<String> trs = rows(html.substring(html.indexOf("<tbody>")));
        assertThat(trs).hasSize(rows.size());
        assertThat(html)
                .contains(
                        "<th scope=\"col\">날짜</th>",
                        "<th scope=\"col\">상태</th>",
                        "<th scope=\"col\">수집</th>",
                        "<th scope=\"col\">새로 들어온 저장소</th>",
                        "<th scope=\"col\">계속 있는 저장소</th>",
                        "<th scope=\"col\">짧은 소개 사유</th>",
                        "<th scope=\"col\">AI 비용</th>",
                        "<th scope=\"col\">발송</th>",
                        "<th scope=\"col\">미리보기</th>",
                        "<th scope=\"col\">알림 기록</th>");
        for (int i = 0; i < rows.size(); i++) {
            AdminRunRowView row = rows.get(i);
            String tr = trs.get(i);
            assertThat(tr)
                    .contains(
                            "<a href=\"" + row.url() + "\">" + row.dateLabel() + "</a>",
                            "<span>" + row.statusLabel() + "</span>",
                            ">" + esc(row.collectSummary()) + "<",
                            ">새 " + row.newCount() + " (전체 " + row.fullCount() + " · 다시 돌아온 " + row.returnCount()
                                    + " · 짧은 " + row.shortCount() + ")<",
                            ">계속 " + row.stayCount() + "<",
                            ">" + row.aiCost() + "<",
                            ">" + esc(row.sendSummary()) + "<",
                            ">" + (row.preview() ? "예" : "아니오") + "<");
            if (row.shortReasons() != null) {
                assertThat(tr).contains(">" + row.shortReasons() + "<");
            }
            for (String alert : row.alerts()) {
                assertThat(tr).contains("<li>" + alert + "</li>");
            }
            assertThat(tr.contains("<span class=\"running\">실행 중</span>")).isEqualTo(row.running());
        }
    }

    @Test
    void A1_칸은_04_10_2_순서로_새로_들어온_레포_다음에_계속_있는_레포다() throws Exception {
        assertThat(Jsoup.parse(render("runs", "list"))
                        .select("table.runs thead th")
                        .eachText())
                .containsExactly(
                        "날짜", "상태", "수집", "새로 들어온 저장소", "계속 있는 저장소", "짧은 소개 사유", "AI 비용", "발송", "미리보기", "알림 기록");
        AdminRunRowView row = samples.adminRuns("list").model().rows().getFirst();
        List<String> cells = Jsoup.parse(render("runs", "list"))
                .select("table.runs tbody tr")
                .first()
                .select("> td")
                .eachText();
        assertThat(cells.get(3))
                .isEqualTo("새 " + row.newCount() + " (전체 " + row.fullCount() + " · 다시 돌아온 " + row.returnCount()
                        + " · 짧은 " + row.shortCount() + ")");
        assertThat(cells.get(4)).isEqualTo("계속 " + row.stayCount());
    }

    @Test
    void A1_running_행이_있으면_10초_새로_고침이_있고_없으면_없다() throws Exception {
        assertThat(samples.adminRuns("list").model().rows()).anyMatch(AdminRunRowView::running);
        assertThat(render("runs", "list")).contains(REFRESH);
        assertThat(samples.adminRuns("list-production").model().rows()).noneMatch(AdminRunRowView::running);
        assertThat(render("runs", "list-production")).doesNotContain("http-equiv=\"refresh\"");
    }

    @Test
    void A1_행이_없으면_빈_목록_문구이고_표가_없다() throws Exception {
        String html = render("runs", "empty");
        assertThat(html).contains("아직 기록이 없어요.").doesNotContain("<table");
        assertThat(render("runs", "list")).doesNotContain("아직 기록이 없어요.");
    }

    // ── A2 날짜 상세 ─────────────────────────────────────────

    @Test
    void A2_batchRunnable_previewResendable이_false면_버튼이_없다() throws Exception {
        AdminRunDetailView running = samples.adminRun("running").model();
        assertThat(running.batchRunnable()).isFalse();
        assertThat(running.previewResendable()).isFalse();
        String html = render("run", "running");
        assertThat(html)
                .doesNotContain("배치 실행</button>", "미리보기 메일 다시 보내기", "action=\"/admin/batch\"", "class=\"actions\"");
    }

    @Test
    void A2_실행_버튼은_각각_POST_폼이고_배치_실행은_hidden_date를_담는다() throws Exception {
        AdminRunDetailView run = samples.adminRun("failed").model();
        String html = render("run", "all-buttons");
        assertThat(html)
                .contains(
                        "<form method=\"post\" action=\"/admin/batch\">\n"
                                + "            <input type=\"hidden\" name=\"date\" value=\""
                                + run.summary().date() + "\">\n"
                                + "            <button type=\"submit\">배치 실행</button>",
                        "<form method=\"post\" action=\"/admin/runs/"
                                + run.summary().date() + "/preview-mail\">\n"
                                + "            <button type=\"submit\">미리보기 메일 다시 보내기</button>");

        // sent: 미리보기만, none: 배치 실행만
        String sent = render("run", "sent");
        assertThat(sent).contains("미리보기 메일 다시 보내기").doesNotContain("배치 실행</button>");
        String none = render("run", "none");
        assertThat(none).contains("배치 실행</button>").doesNotContain("미리보기 메일 다시 보내기");
    }

    @Test
    void A2_reanalyzable이_false인_레포는_다시_분석_버튼이_없다() throws Exception {
        for (String scenario : List.of("sent", "failed", "running")) {
            String html = render("run", scenario);
            for (AdminRepoView repo : samples.adminRun(scenario).model().repos()) {
                String row = repoRow(html, repo.anchorId());
                String form = "<form method=\"post\" action=\"" + repo.reanalyzeUrl() + "\">";
                assertThat(row.contains(form))
                        .as(scenario + " " + repo.fullName())
                        .isEqualTo(repo.reanalyzable());
                assertThat(row.contains("다시 분석</button>")).isEqualTo(repo.reanalyzable());
            }
        }
        assertThat(samples.adminRun("failed").model().repos())
                .anyMatch(r -> !r.reanalyzable())
                .anyMatch(AdminRepoView::reanalyzable);
    }

    @Test
    void A2_레포_행에_anchorId가_있고_11_2의_칸이_순위순으로_나온다() throws Exception {
        String html = render("run", "failed");
        List<AdminRepoView> repos = samples.adminRun("failed").model().repos();
        List<String> ids = Pattern.compile("<tr class=\"repo\" id=\"([^\"]+)\">")
                .matcher(html)
                .results()
                .map(r -> r.group(1))
                .toList();
        assertThat(ids)
                .containsExactlyElementsOf(
                        repos.stream().map(AdminRepoView::anchorId).toList());
        for (AdminRepoView repo : repos) {
            String row = repoRow(html, repo.anchorId());
            assertThat(row)
                    .contains(
                            ">" + repo.rankLabel() + "<",
                            "<a href=\"" + repo.githubUrl() + "\">" + repo.fullName() + "</a>",
                            ">" + repo.kindLabel() + "<",
                            ">" + repo.volumeLabel() + "<",
                            "<a href=\"" + repo.inputUrl() + "\">AI 입력 보기</a>");
            if (repo.shortReasonLabel() != null) {
                assertThat(row).contains("<span>" + repo.shortReasonLabel() + "</span>");
            }
            if (repo.shortReasonDetail() != null) {
                assertThat(row).contains(">" + esc(repo.shortReasonDetail()) + "<");
            }
            if (repo.cost() != null) {
                assertThat(row).contains(">" + repo.cost() + "<");
            }
            if (repo.analyzedAtLabel() != null) {
                assertThat(row).contains(">" + repo.analyzedAtLabel() + "<");
            }
        }
    }

    @Test
    void A2_레포_표는_04_10_2_순서로_구분과_AI를_부르지_않은_이유_칸이_있고_이유가_없으면_빈_칸이다() throws Exception {
        Document html = Jsoup.parse(render("run", "failed"));
        assertThat(html.select("table.repos thead th").eachText())
                .containsExactly(
                        "순위", "저장소", "구분", "분량", "AI를 부르지 않은 이유", "짧은 소개 사유", "AI 모델", "비용", "분석 시각", "AI 입력", "다시 분석");
        List<AdminRepoView> repos = samples.adminRun("failed").model().repos();
        assertThat(repos).anyMatch(r -> r.skipLabel() != null).anyMatch(r -> r.skipLabel() == null);
        for (AdminRepoView repo : repos) {
            var cells = html.getElementById(repo.anchorId()).select("> td");
            assertThat(cells).as(repo.fullName()).hasSize(11);
            assertThat(cells.get(2).text()).isEqualTo(repo.kindLabel());
            assertThat(cells.get(3).text()).isEqualTo(repo.volumeLabel());
            var skip = cells.get(4);
            if (repo.skipLabel() == null) {
                assertThat(skip.children()).as(repo.fullName()).isEmpty();
                assertThat(skip.text()).isEmpty();
            } else {
                assertThat(skip.select("> span.text-muted").eachText()).containsExactly(repo.skipLabel());
            }
        }
        assertThat(html.select("tr.repo-detail > td").eachAttr("colspan")).containsOnly("11");
        assertThat(RenderedCss.resolve(
                        RenderedCss.declaration(renderedAdminCss(), ".text-muted", "color"),
                        RenderedCss.rootVariables(renderedAdminCss())))
                .isEqualTo(resolved(renderedAdminCss(), ".reason-detail", "color"));
    }

    @Test
    void A2_계속_있는_레포와_변화_없는_다시_돌아온_레포에는_다시_분석_버튼이_없다() throws Exception {
        String html = render("run", "failed");
        List<AdminRepoView> notAnalyzable = samples.adminRun("failed").model().repos().stream()
                .filter(r -> r.skipLabel() != null)
                .toList();
        assertThat(notAnalyzable).extracting(AdminRepoView::kindLabel).contains("계속 있는 저장소", "다시 돌아온 저장소");
        for (AdminRepoView repo : notAnalyzable) {
            assertThat(repo.reanalyzable()).isFalse();
            assertThat(repoRow(html, repo.anchorId())).doesNotContain("다시 분석</button>", "<form");
        }
    }

    @Test
    void A2_다시_분석할_수_없는_레포_안내는_서버가_준_04_10_3_문구로_나온다() throws Exception {
        assertThat(AdminNotice.REANALYZE_NOT_ANALYZABLE.label()).isEqualTo("AI 분석 대상이 아니에요(계속 있거나, 변화 없이 다시 돌아온 저장소).");
        assertThat(render("run", "failed", "notice", AdminNotice.REANALYZE_NOT_ANALYZABLE.name()))
                .contains("<p class=\"notice notice--warning\">" + esc(AdminNotice.REANALYZE_NOT_ANALYZABLE.label())
                        + "</p>");
    }

    @Test
    void A2_AI_원본_출력과_실패_이유는_details_안_pre이고_원본이_없으면_기록_없음이다() throws Exception {
        String html = render("run", "failed");
        List<AdminRepoView> repos = samples.adminRun("failed").model().repos();
        assertThat(repos)
                .anyMatch(r -> r.aiRawOutput() == null)
                .anyMatch(r -> r.aiRawOutput() != null)
                .anyMatch(r -> r.aiFailureReason() != null);
        for (AdminRepoView repo : repos) {
            String details = detailsAfter(html, repo.anchorId());
            String raw = repo.aiRawOutput() == null ? "(기록 없음)" : esc(repo.aiRawOutput());
            assertThat(details).contains("<pre>" + raw + "</pre>");
            if (repo.aiFailureReason() != null) {
                assertThat(details).contains("<pre>" + esc(repo.aiFailureReason()) + "</pre>");
            }
        }
    }

    @Test
    void A2_AI_글과_레포_이름의_HTML은_이스케이프된다() throws Exception {
        String html = render("run", "xss");
        assertThat(html)
                .doesNotContain(AdminPageProbeController.XSS)
                .doesNotContain("<script")
                .contains(
                        esc("raw " + AdminPageProbeController.XSS),
                        esc("fail " + AdminPageProbeController.XSS),
                        esc("detail " + AdminPageProbeController.XSS));
    }

    @Test
    void A2_AI_모델과_거절의_HTML은_이스케이프된다() throws Exception {
        String html = render("run", "xss");
        assertThat(html)
                .doesNotContain(AdminPageProbeController.XSS)
                .doesNotContain("<script")
                .contains(
                        "<td>" + esc("model " + AdminPageProbeController.XSS) + "</td>",
                        "<p>" + esc("refusal " + AdminPageProbeController.XSS) + "</p>");
    }

    @Test
    void A2_mailUrl이_있으면_iframe_src가_그_값이고_새_창_링크가_있다() throws Exception {
        AdminRunDetailView run = samples.adminRun("sent").model();
        String html = render("run", "sent");
        assertThat(html)
                .contains(
                        "<iframe class=\"mail-frame\" src=\"" + run.mailUrl() + "\"",
                        "<a href=\"" + run.mailUrl() + "\" target=\"_blank\" rel=\"noopener\">새 창으로 열기</a>");
        assertThat(declaration(adminCss(), ".mail-frame", "height")).isEqualTo("800px");
    }

    @Test
    void A2_exists가_false면_기록_없음_문구이고_레포_표와_메일이_없다() throws Exception {
        String html = render("run", "none");
        assertThat(html).contains("이 날짜에는 배치 기록이 없어요.").doesNotContain("<iframe", "class=\"repo\"");
        assertThat(render("run", "sent")).doesNotContain("이 날짜에는 배치 기록이 없어요.");
    }

    @Test
    void A2_제목과_요약_칸이_나오고_실행_중이면_새로_고침한다() throws Exception {
        AdminRunDetailView run = samples.adminRun("failed").model();
        String html = render("run", "failed");
        assertThat(html)
                .contains(
                        "<h1>" + run.summary().dateLabel() + "</h1>",
                        ">" + run.summary().shortReasons() + "<",
                        ">" + esc(run.summary().sendSummary()) + "<",
                        "<li>" + run.summary().alerts().getFirst() + "</li>");
        assertThat(html).doesNotContain("http-equiv=\"refresh\"");
        assertThat(render("run", "running")).contains(REFRESH, "<span class=\"running\">실행 중</span>");
    }

    // ── A4 AI 입력 ────────────────────────────────────────────

    @Test
    void A4는_두_프롬프트를_pre로_보여_준다() throws Exception {
        AdminAnalysisInputView input = samples.adminInput("default").model();
        String html = render("input", "default");
        assertThat(html)
                .contains(
                        "<h1>" + input.fullName() + " · " + input.dateLabel() + " AI 입력</h1>",
                        "<a href=\"" + input.backUrl() + "\">돌아가기</a>",
                        "<pre class=\"prompt\">" + esc(input.systemPrompt()) + "</pre>",
                        "<pre class=\"prompt\">" + esc(input.userPrompt()) + "</pre>",
                        "지금 설정으로 다시 만든 입력이에요. 실제 분석 때와 설정이 달랐다면 다를 수 있어요.");
        assertThat(html).doesNotContain("AI에 넘긴 입력이 없어요(그날 상세 수집에 실패했거나, 계속 있거나, 변화 없이 다시 돌아온 저장소).");
    }

    @Test
    void A4_입력이_없으면_입력_없음_문구이고_pre가_없다() throws Exception {
        String html = render("input", "none");
        assertThat(html)
                .contains("AI에 넘긴 입력이 없어요(그날 상세 수집에 실패했거나, 계속 있거나, 변화 없이 다시 돌아온 저장소).")
                .doesNotContain("<pre");
    }

    // ── A5 설정 확인 ─────────────────────────────────────────

    @Test
    void A5는_설정_칸과_비밀값마다_있음_없음만_나온다() throws Exception {
        for (String scenario : List.of("production", "development")) {
            AdminSettingsView settings = samples.adminSettings(scenario).model();
            String html = render("settings", scenario);
            assertThat(html)
                    .contains(
                            row("실행 환경", settings.environmentLabel()),
                            row("미리보기 모드", settings.previewMode() ? "켜짐" : "꺼짐"),
                            row("AI 모델", settings.llmModel()),
                            row("effort", settings.llmEffort()),
                            row("하루 비용 한도", settings.dailyCostLimit()),
                            row("스케줄러", settings.scheduleEnabled() ? "켜짐" : "꺼짐"),
                            row("정기 배치 07:50 마감", settings.deadlineEnabled() ? "켜짐" : "꺼짐"),
                            row("공개 기준 주소", settings.publicBaseUrl()),
                            row("운영자 주소", settings.operatorAddress()),
                            "설정은 여기서 바꿀 수 없어요. 환경 변수를 바꾸고 앱을 다시 시작해 주세요.");
            List<String> secretRows = Pattern.compile("<th scope=\"row\"><code>([A-Z_]+)</code></th>\\s*"
                            + "<td class=\"(present|absent)\">([^<]*)</td>")
                    .matcher(html)
                    .results()
                    .map(r -> r.group(1) + "=" + r.group(3))
                    .toList();
            assertThat(secretRows)
                    .containsExactlyElementsOf(settings.secrets().stream()
                            .map(s -> s.name() + "=" + (s.present() ? "있음" : "없음"))
                            .toList());
            assertThat(settings.secrets()).extracting(AdminSecretView::present).contains(true, false);
        }
    }

    static String row(String label, String value) {
        return "<tr><th scope=\"row\">" + label + "</th><td>" + value + "</td></tr>";
    }

    // ── 배치 실행 확인 ────────────────────────────────────────

    @Test
    void 확인_화면은_date와_confirm_yes를_hidden으로_담은_POST_폼과_취소_링크다() throws Exception {
        AdminConfirmView confirm = samples.adminConfirm("default").model();
        String html = render("confirm", "default");
        assertThat(html)
                .contains(
                        "<form method=\"post\" action=\"" + confirm.actionUrl() + "\">",
                        "<input type=\"hidden\" name=\"date\" value=\"" + confirm.dateValue() + "\">",
                        "<input type=\"hidden\" name=\"confirm\" value=\"yes\">",
                        ">구독자에게 보내기</button>",
                        "<a class=\"button-link\" href=\"" + confirm.cancelUrl() + "\">취소</a>",
                        "운영 앱이고 미리보기 모드가 꺼져 있어요. 이 실행은 " + confirm.dateLabel()
                                + " 메일을 구독자 모두에게 보낼 수 있어요. 같은 날짜 메일은 한 사람에게 두 번 가지 않아요.");
        assertThat(html).contains("env-band--production");
    }

    // ── 공통: POST는 HTML 폼, 바깥 자원 없음 ────────────────────────

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("모든_화면")
    void 모든_POST는_JavaScript_없는_HTML_폼이고_불러오는_자원은_앱_안의_주소다(String page, String scenario) throws Exception {
        String html = render(page, scenario);
        assertThat(html).doesNotContainPattern("(?i)<script|\\son[a-z]+=\"");
        Pattern.compile("<form\\b[^>]*>")
                .matcher(html)
                .results()
                .map(MatchResult::group)
                .forEach(f -> assertThat(f).contains("method=\"post\"").containsPattern("action=\"/admin[/\"]"));
        List<String> loaded = Pattern.compile("<(link|script|img|iframe|source)\\b[^>]*\\s(href|src)=\"([^\"]*)\"")
                .matcher(html)
                .results()
                .map(r -> r.group(3))
                .toList();
        assertThat(loaded).isNotEmpty().allSatisfy(u -> assertThat(u).startsWith("/admin/"));
    }

    @Test
    void 관리_템플릿은_공개_화면_조각을_쓰지_않는다() throws IOException {
        try (Stream<Path> files = Files.list(ADMIN_TEMPLATES)) {
            List<Path> templates =
                    files.filter(p -> p.toString().endsWith(".html")).toList();
            assertThat(templates).hasSize(10);
            for (Path t : templates) {
                assertThat(Files.readString(t).replaceAll("(?s)<!--.*?-->", ""))
                        .as(t.toString())
                        .doesNotContain("~{fragments/", "site.css");
            }
        }
    }

    // ── 도우미 ────────────────────────────────────────────────

    static String adminCss() throws IOException {
        return Files.readString(ADMIN_CSS).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** {@code selector { ... }} 규칙(선택자가 정확히 이것인 첫 규칙)의 {@code property} 값. */
    static String declaration(String css, String selector, String property) {
        Matcher rule = Pattern.compile("(?m)^" + Pattern.quote(selector) + "\\s*\\{([^}]*)}")
                .matcher(css);
        assertThat(rule.find()).as(selector).isTrue();
        Matcher decl = Pattern.compile("(?:^|[;\\s])" + Pattern.quote(property) + "\\s*:\\s*([^;]+)")
                .matcher(rule.group(1));
        assertThat(decl.find()).as(selector + " " + property).isTrue();
        return decl.group(1).trim();
    }

    static double contrast(String a, String b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    static double luminance(String hex) {
        int rgb = Integer.parseInt(hex.substring(1), 16);
        double[] c = {(rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff};
        for (int i = 0; i < 3; i++) {
            double v = c[i] / 255.0;
            c[i] = v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
    }

    /** Thymeleaf {@code th:text}의 HTML 이스케이프(&amp;, &lt;, &gt;, &quot;, &#39;만 바꾼다. "·" 같은 글자는 그대로). */
    static String esc(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    static int count(String s, String part) {
        return s.split(Pattern.quote(part), -1).length - 1;
    }

    /** 첫 {@code <tbody>} 안의 {@code <tr>} 목록. */
    static List<String> rows(String fromTbody) {
        String body = fromTbody.substring(0, fromTbody.indexOf("</tbody>"));
        return Pattern.compile("(?s)<tr\\b.*?</tr>")
                .matcher(body)
                .results()
                .map(MatchResult::group)
                .toList();
    }

    /** {@code id="{anchorId}"} 레포 행. */
    static String repoRow(String html, String anchorId) {
        int start = html.indexOf("<tr class=\"repo\" id=\"" + anchorId + "\">");
        assertThat(start).as(anchorId).isNotNegative();
        return html.substring(start, html.indexOf("</tr>", start));
    }

    /** 레포 행 바로 아래 접는 영역. */
    static String detailsAfter(String html, String anchorId) {
        int start = html.indexOf("<tr class=\"repo\" id=\"" + anchorId + "\">");
        int open = html.indexOf("<details>", start);
        assertThat(html.indexOf("<tr class=\"repo\"", start + 1) < 0
                        || html.indexOf("<tr class=\"repo\"", start + 1) > open)
                .isTrue();
        return html.substring(open, html.indexOf("</details>", open));
    }
}
