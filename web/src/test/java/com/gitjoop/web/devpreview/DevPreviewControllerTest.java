package com.gitjoop.web.devpreview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.HomeSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.HomeRepoView;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.render.RenderedMail;
import com.gitjoop.web.WebSliceTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** 수용 기준: local 프로필에서 05-tickets.md §3.1 표의 모든 시나리오가 미리 보기 주소로 200을 돌려준다. */
@WebSliceTest
@ActiveProfiles("local")
class DevPreviewControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    DevPreviewController controller;

    @Autowired
    SiteView site;

    @Autowired
    ThemeView theme;

    @Autowired
    MailTemplateRenderer templateRenderer;

    String body(String template, String scenario) throws Exception {
        return mvc.perform(get("/_dev/preview/" + template).param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    /** 실제 발송이 쓰는 렌더러 (BE-025 수용 기준: 미리 보기 본문이 이 결과와 같다). */
    MailContentRenderer realRenderer() {
        return new MailContentRenderer(templateRenderer, site, theme);
    }

    /** §3.1 표: 대상별 시나리오를 그 대상을 쓰는 템플릿마다. */
    static Stream<Arguments> 표의_시나리오() {
        Stream.Builder<Arguments> b = Stream.builder();
        for (String s : new String[] {"full", "preview", "small", "empty-handed"}) { // digest
            b.add(Arguments.of("pages/archive-detail", s));
            b.add(Arguments.of("mail/daily.html", s));
            b.add(Arguments.of("mail/daily.txt", s));
        }
        for (String s : new String[] {"latest", "older", "no-sample", "none"}) { // W1 (BE-104)
            b.add(Arguments.of("pages/home", s));
        }
        for (String s : new String[] {"repos", "search", "empty-result", "empty-archive", "no-description", "categories"
        }) { // repoArchive (BE-071)
            b.add(Arguments.of("pages/repo-archive", s));
        }
        for (String s : new String[] {"list", "empty", "many-months", "month"}) { // archive (BE-142)
            b.add(Arguments.of("pages/archive-list", s));
        }
        for (String s : new String[] {
            "repo",
            "repo-dated",
            "repo-no-description",
            "repo-no-image",
            "repo-short-only",
            "repo-many-days",
            "repo-many-days-dated"
        }) { // repo (BE-072)
            b.add(Arguments.of("pages/repo", s));
        }
        for (String s : new String[] {"blank", "invalid-email", "consent-required"}) { // form
            b.add(Arguments.of("pages/subscribe", s));
        }
        for (String s : new String[] {"blank", "empty", "too-long", "limited"}) { // inquiry (BE-148)
            b.add(Arguments.of("pages/contact", s));
        }
        b.add(Arguments.of("pages/contact-sent", "default"));
        return Stream.concat(b.build(), 관리_화면_시나리오());
    }

    /** 05-tickets.md §10.2 "가짜 데이터" (BE-039). */
    static Stream<Arguments> 관리_화면_시나리오() {
        return Stream.of(
                Arguments.of("admin/overview", "default"),
                Arguments.of("admin/overview", "empty"),
                Arguments.of("admin/runs", "list"),
                Arguments.of("admin/runs", "list-production"),
                Arguments.of("admin/runs", "empty"),
                Arguments.of("admin/run", "sent"),
                Arguments.of("admin/run", "failed"),
                Arguments.of("admin/run", "running"),
                Arguments.of("admin/run", "none"),
                Arguments.of("admin/input", "default"),
                Arguments.of("admin/input", "none"),
                Arguments.of("admin/settings", "production"),
                Arguments.of("admin/settings", "development"),
                Arguments.of("admin/confirm", "default"),
                Arguments.of("admin/repos", "list"),
                Arguments.of("admin/repos", "search"),
                Arguments.of("admin/repos", "empty"),
                Arguments.of("admin/repo", "described"),
                Arguments.of("admin/repo", "hidden"),
                Arguments.of("admin/repo", "none"),
                Arguments.of("admin/repo", "corrected"),
                Arguments.of("admin/repo", "correction-error"),
                Arguments.of("admin/inquiries", "list"),
                Arguments.of("admin/inquiries", "filtered"),
                Arguments.of("admin/inquiries", "empty"));
    }

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("표의_시나리오")
    void 표의_모든_시나리오가_200이다(String template, String scenario) throws Exception {
        mvc.perform(get("/_dev/preview/" + template).param("scenario", scenario))
                .andExpect(status().isOk());
    }

    @Test
    void 모든_템플릿_파일이_미리_보기에_있고_시나리오마다_200이다() throws Exception {
        // 02-architecture.md §6.2·§6.4의 템플릿 전부
        assertThat(controller.scenarios().keySet())
                .containsExactlyInAnyOrder(
                        "pages/home",
                        "pages/subscribe",
                        "pages/subscribe-sent",
                        "pages/verify",
                        "pages/verify-done",
                        "pages/verify-expired",
                        "pages/unsubscribe",
                        "pages/unsubscribe-done",
                        "pages/repo-archive",
                        "pages/archive-list",
                        "pages/archive-detail",
                        "pages/repo",
                        "pages/privacy",
                        "pages/contact",
                        "pages/contact-sent",
                        "error/404",
                        "error/500",
                        "mail/daily.html",
                        "mail/daily.txt",
                        "mail/verify.html",
                        "mail/verify.txt",
                        "mail/welcome.html",
                        "mail/welcome.txt",
                        "admin/overview",
                        "admin/runs",
                        "admin/run",
                        "admin/input",
                        "admin/settings",
                        "admin/confirm",
                        "admin/repos",
                        "admin/repo",
                        "admin/inquiries");
        for (var entry : controller.scenarios().entrySet()) {
            for (String scenario : entry.getValue()) {
                mvc.perform(get("/_dev/preview/" + entry.getKey()).param("scenario", scenario))
                        .andExpect(status().isOk());
            }
        }
    }

    @Test
    void 웹_템플릿은_뷰로_렌더링되고_공통_모델_속성과_시나리오_값이_들어간다() throws Exception {
        MvcResult result = mvc.perform(get("/_dev/preview/pages/archive-detail").param("scenario", "preview"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/archive-detail"))
                .andExpect(model().attributeExists("site", "theme", "meta", "digest"))
                .andExpect(content().string(containsString("새로 들어온 저장소")))
                .andReturn();

        var model = result.getModelAndView().getModel();
        assertThat(((DigestView) model.get("digest")).preview()).isTrue();
        assertThat(((SiteView) model.get("site")).baseUrl()).isEqualTo("https://gitjoop.test");
        assertThat(((ThemeView) model.get("theme")).light()).containsKey("accent");
        assertThat(((PageMeta) model.get("meta")).title()).isEqualTo("깃줍");
    }

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("관리_화면_시나리오")
    void 관리_화면은_뷰로_렌더링되고_admin_notice와_화면_모델이_들어간다(String template, String scenario) throws Exception {
        String modelName = template.substring("admin/".length());
        var screen = switch (modelName) {
            case "overview" -> admins().adminOverview(scenario);
            case "runs" -> admins().adminRuns(scenario);
            case "run" -> admins().adminRun(scenario);
            case "input" -> admins().adminInput(scenario);
            case "settings" -> admins().adminSettings(scenario);
            case "confirm" -> admins().adminConfirm(scenario);
            case "repos" -> admins().adminRepos(scenario);
            case "repo" -> admins().adminRepo(scenario);
            case "inquiries" -> admins().adminInquiries(scenario);
            default -> throw new IllegalArgumentException(modelName);
        };
        mvc.perform(get("/_dev/preview/" + template).param("scenario", scenario))
                .andExpect(status().isOk())
                .andExpect(view().name(template))
                .andExpect(model().attribute("admin", screen.admin()))
                .andExpect(model().attribute("notice", screen.notice()))
                .andExpect(model().attribute(modelName, screen.model()))
                // FE-006: 실제 관리 템플릿의 실행 환경 띠와 화면 문구
                .andExpect(content()
                        .string(containsString("<div class=\"env-band env-band--"
                                + screen.admin().environment().name().toLowerCase(Locale.ROOT) + "\">"
                                + screen.admin().environmentLabel() + " · " + site.name() + " 관리</div>")))
                .andExpect(content().string(containsString(관리_화면_문구(template, scenario))));
    }

    /** FE-006: 시나리오마다 나와야 하는 04-ui-design.md §11.2·§11.3 문구. */
    static String 관리_화면_문구(String template, String scenario) {
        return switch (template + "?" + scenario) {
            case "admin/overview?default" -> "수집 실패·놓침 2일 (11/28, 11/27)";
            case "admin/overview?empty" -> "오늘 기록 없음 / 한도 $5.00";
            case "admin/runs?list" -> "<span class=\"running\">실행 중</span>";
            case "admin/runs?list-production" -> "배치를 시작했어요. 끝나면 상태가 바뀝니다.";
            case "admin/runs?empty" -> "아직 기록이 없어요.";
            case "admin/run?sent" -> "미리보기 메일 다시 보내기";
            case "admin/run?failed" -> "(기록 없음)";
            case "admin/run?running" -> "<meta http-equiv=\"refresh\" content=\"10\">";
            case "admin/run?none" -> "이 날짜에는 배치 기록이 없어요.";
            case "admin/input?default" -> "지금 설정으로 다시 만든 입력이에요.";
            case "admin/input?none" -> "AI에 넘긴 입력이 없어요(그날 상세 수집에 실패했거나, 계속 있거나, 변화 없이 다시 돌아온 저장소).";
            case "admin/settings?production", "admin/settings?development" ->
                "설정은 여기서 바꿀 수 없어요. 환경 변수를 바꾸고 앱을 다시 시작해 주세요.";
            case "admin/confirm?default" -> "운영 앱이고 미리보기 모드가 꺼져 있어요.";
            case "admin/repos?list", "admin/repos?search", "admin/repos?empty" -> "<h1>저장소</h1>";
            case "admin/repo?described" -> "<h1>acme/turbo-lint</h1>";
            case "admin/repo?hidden" -> "<h1>byte/dance-ui</h1>";
            case "admin/repo?none" -> "<h1>edge/proxy</h1>";
            case "admin/repo?corrected" -> "운영자가 고친 값: 한 문장 설명(12/3)";
            case "admin/repo?correction-error" -> "한 문장 설명은 200자까지 적을 수 있어요.";
            case "admin/inquiries?list" -> "&lt;script&gt;";
            case "admin/inquiries?filtered" -> "문의 확인을 취소했어요.";
            case "admin/inquiries?empty" -> "<h1>문의</h1>";
            default -> throw new IllegalArgumentException(template + "?" + scenario);
        };
    }

    @Test
    void 목록_페이지에_관리_템플릿_5개가_있다() throws Exception {
        mvc.perform(get("/_dev/preview"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/_dev/preview/admin/runs?scenario=list-production")))
                .andExpect(content().string(containsString("/_dev/preview/admin/run?scenario=failed")))
                .andExpect(content().string(containsString("/_dev/preview/admin/input?scenario=none")))
                .andExpect(content().string(containsString("/_dev/preview/admin/settings?scenario=development")))
                .andExpect(content().string(containsString("/_dev/preview/admin/confirm?scenario=default")));
    }

    DigestSamples samples() {
        return new DigestSamples(site.baseUrl());
    }

    AdminSamples admins() {
        return new AdminSamples(site.baseUrl());
    }

    @Test
    void 레포_아카이브_categories는_9줄로_열린다() throws Exception {
        assertThat(Jsoup.parse(body("pages/repo-archive", "categories")).select(".repo-row"))
                .hasSize(9);
    }

    @Test
    void W1_none은_latest가_null이다() throws Exception {
        mvc.perform(get("/_dev/preview/pages/home").param("scenario", "none"))
                .andExpect(status().isOk())
                .andExpect(model().attributeDoesNotExist("digest"))
                .andExpect(model().attribute("latest", (Object) null))
                .andExpect(model().attributeExists("form"));
    }

    @Test
    void W1_latest는_샘플_digest로_만든_latest가_있다() throws Exception {
        HomePreviewView latest = new HomeSamples(site.baseUrl()).home("latest");
        assertThat(latest.board()).extracting(HomeRepoView::rank).containsExactly(1, 2, 3);
        mvc.perform(get("/_dev/preview/pages/home").param("scenario", "latest"))
                .andExpect(status().isOk())
                .andExpect(model().attributeDoesNotExist("digest"))
                .andExpect(model().attribute("latest", latest));
    }

    @Test
    void 메일_텍스트_템플릿은_text_plain으로_돌려준다() throws Exception {
        mvc.perform(get("/_dev/preview/mail/daily.txt").param("scenario", "full"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string(containsString("오늘 주운 저장소")));
    }

    @ParameterizedTest(name = "digest={0}")
    @ValueSource(strings = {"full", "preview", "small", "empty-handed"})
    void 정기_메일_미리_보기는_같은_digest로_MailContentRenderer가_만든_HTML_텍스트와_같다(String scenario) throws Exception {
        RenderedMail expected = realRenderer()
                .daily(
                        new DigestSamples(site.baseUrl()).digest(scenario),
                        "https://gitjoop.test/unsubscribe?token=sample-unsubscribe-token");

        assertThat(body("mail/daily.html", scenario)).isEqualTo(expected.html()).isNotBlank();
        assertThat(body("mail/daily.txt", scenario)).isEqualTo(expected.text()).isNotBlank();
    }

    @Test
    void 인증_메일_미리_보기는_MailContentRenderer가_만든_HTML_텍스트와_같다() throws Exception {
        RenderedMail expected =
                realRenderer().verification("https://gitjoop.test/subscribe/verify?token=sample-verify-token");

        assertThat(body("mail/verify.html", "default"))
                .isEqualTo(expected.html())
                .isNotBlank();
        assertThat(body("mail/verify.txt", "default"))
                .isEqualTo(expected.text())
                .isNotBlank();
    }

    @Test
    void 시나리오를_빼면_첫_번째_시나리오를_쓴다() throws Exception {
        mvc.perform(get("/_dev/preview/pages/repo"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("repo"));
    }

    @Test
    void 없는_템플릿이나_시나리오는_404다() throws Exception {
        mvc.perform(get("/_dev/preview/pages/nope")).andExpect(status().isNotFound());
        mvc.perform(get("/_dev/preview/pages/repo").param("scenario", "nope")).andExpect(status().isNotFound());
    }

    @Test
    void 목록_페이지에_digest_empty_handed_주소가_있고_빈손_digest로_그려진다() throws Exception {
        mvc.perform(get("/_dev/preview"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/_dev/preview/pages/archive-detail?scenario=empty-handed")))
                .andExpect(content().string(containsString("/_dev/preview/mail/daily.html?scenario=empty-handed")))
                .andExpect(content().string(containsString("/_dev/preview/mail/daily.txt?scenario=empty-handed")));
        mvc.perform(get("/_dev/preview/pages/archive-detail").param("scenario", "empty-handed"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("digest", samples().digest("empty-handed")));
    }

    @Test
    void 목록_페이지에_모든_주소가_있고_알림_항목은_없다() throws Exception {
        String html = mvc.perform(get("/_dev/preview"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        List<String> urls = controller.scenarios().entrySet().stream()
                .flatMap(e -> e.getValue().stream().map(s -> "/_dev/preview/" + e.getKey() + "?scenario=" + s))
                .toList();
        assertThat(Jsoup.parse(html).select("a[href]").eachAttr("href"))
                .isNotEmpty()
                .containsExactlyElementsOf(urls);
        assertThat(html).doesNotContain("alert");
    }
}
