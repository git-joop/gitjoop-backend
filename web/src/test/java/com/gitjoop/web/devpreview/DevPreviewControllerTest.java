package com.gitjoop.web.devpreview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.core.view.sample.SampleViews;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.render.RenderedMail;
import com.gitjoop.web.WebSliceTest;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** 수용 기준: local 프로필에서 05-tickets.md §3.1 표의 모든 시나리오가 미리 보기 주소로 200을 돌려준다. */
@WebSliceTest
@ActiveProfiles("local")
class DevPreviewControllerTest {

    @Autowired MockMvc mvc;
    @Autowired DevPreviewController controller;
    @Autowired SiteView site;
    @Autowired ThemeView theme;
    @Autowired MailTemplateRenderer templateRenderer;

    String body(String template, String scenario) throws Exception {
        return mvc.perform(get("/_dev/preview/" + template).param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** 실제 발송이 쓰는 렌더러 (BE-025 수용 기준: 미리 보기 본문이 이 결과와 같다). */
    MailContentRenderer realRenderer() {
        return new MailContentRenderer(templateRenderer, site, theme);
    }

    /** §3.1 표: 대상별 시나리오를 그 대상을 쓰는 템플릿마다. */
    static Stream<Arguments> 표의_시나리오() {
        Stream.Builder<Arguments> b = Stream.builder();
        for (String s : new String[] {"full", "preview", "small"}) {          // digest
            b.add(Arguments.of("pages/archive-detail", s));
            b.add(Arguments.of("mail/daily.html", s));
            b.add(Arguments.of("mail/daily.txt", s));
        }
        for (String s : new String[] {"latest", "none"}) {                    // W1
            b.add(Arguments.of("pages/home", s));
        }
        for (String s : new String[] {"list", "empty"}) {                     // archive
            b.add(Arguments.of("pages/archive-list", s));
        }
        for (String s : new String[] {"with-intro", "no-intro"}) {            // repo
            b.add(Arguments.of("pages/repo", s));
        }
        for (String s : new String[] {"blank", "invalid-email", "consent-required"}) { // form
            b.add(Arguments.of("pages/subscribe", s));
        }
        for (String s : new String[] {"collect-failed", "collect-missed", "send-missed", "send-interrupted",
                "ai-cost-limit"}) {                                           // alert
            b.add(Arguments.of("mail/operator-alert.txt", s));
        }
        return Stream.concat(b.build(), 관리_화면_시나리오());
    }

    /** 05-tickets.md §10.2 "가짜 데이터" (BE-039). */
    static Stream<Arguments> 관리_화면_시나리오() {
        return Stream.of(
                Arguments.of("admin/runs", "list"), Arguments.of("admin/runs", "list-production"),
                Arguments.of("admin/runs", "empty"),
                Arguments.of("admin/run", "sent"), Arguments.of("admin/run", "failed"),
                Arguments.of("admin/run", "running"), Arguments.of("admin/run", "none"),
                Arguments.of("admin/input", "default"), Arguments.of("admin/input", "none"),
                Arguments.of("admin/settings", "production"), Arguments.of("admin/settings", "development"),
                Arguments.of("admin/confirm", "default"));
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
        assertThat(controller.scenarios().keySet()).containsExactlyInAnyOrder(
                "pages/home", "pages/subscribe", "pages/subscribe-sent", "pages/verify", "pages/verify-done",
                "pages/verify-expired", "pages/unsubscribe", "pages/unsubscribe-done", "pages/archive-list",
                "pages/archive-detail", "pages/repo", "pages/privacy", "error/404", "error/500",
                "mail/daily.html", "mail/daily.txt", "mail/verify.html", "mail/verify.txt",
                "mail/operator-alert.txt",
                "admin/runs", "admin/run", "admin/input", "admin/settings", "admin/confirm");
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
                .andExpect(content().string(containsString("오늘의 탑10")))
                .andReturn();

        var model = result.getModelAndView().getModel();
        assertThat(((DigestView) model.get("digest")).preview()).isTrue();
        assertThat(((SiteView) model.get("site")).baseUrl()).isEqualTo("https://gitjoop.test");
        assertThat(((ThemeView) model.get("theme")).light()).containsKey("accent");
        assertThat(((PageMeta) model.get("meta")).title()).isEqualTo("깃줍");
    }

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("관리_화면_시나리오")
    void 관리_화면은_뷰로_렌더링되고_admin_notice와_화면_모델이_들어간다(String template, String scenario)
            throws Exception {
        String modelName = template.substring("admin/".length());
        var screen = switch (modelName) {
            case "runs" -> samples().adminRuns(scenario);
            case "run" -> samples().adminRun(scenario);
            case "input" -> samples().adminInput(scenario);
            case "settings" -> samples().adminSettings(scenario);
            case "confirm" -> samples().adminConfirm(scenario);
            default -> throw new IllegalArgumentException(modelName);
        };
        mvc.perform(get("/_dev/preview/" + template).param("scenario", scenario))
                .andExpect(status().isOk())
                .andExpect(view().name(template))
                .andExpect(model().attribute("admin", screen.admin()))
                .andExpect(model().attribute("notice", screen.notice()))
                .andExpect(model().attribute(modelName, screen.model()));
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

    SampleViews samples() {
        return new SampleViews(site.baseUrl());
    }

    @Test
    void W1_none은_digest가_null이다() throws Exception {
        mvc.perform(get("/_dev/preview/pages/home").param("scenario", "none"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("digest", (Object) null))
                .andExpect(model().attributeExists("form"));
    }

    @Test
    void 메일_텍스트_템플릿은_text_plain으로_돌려준다() throws Exception {
        mvc.perform(get("/_dev/preview/mail/daily.txt").param("scenario", "full"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string(containsString("오늘 주운 레포")));
    }

    @ParameterizedTest(name = "digest={0}")
    @ValueSource(strings = {"full", "preview", "small"})
    void 정기_메일_미리_보기는_같은_digest로_MailContentRenderer가_만든_HTML_텍스트와_같다(String scenario)
            throws Exception {
        RenderedMail expected = realRenderer().daily(new SampleViews(site.baseUrl()).digest(scenario),
                "https://gitjoop.test/unsubscribe?token=sample-unsubscribe-token");

        assertThat(body("mail/daily.html", scenario)).isEqualTo(expected.html()).isNotBlank();
        assertThat(body("mail/daily.txt", scenario)).isEqualTo(expected.text()).isNotBlank();
    }

    @Test
    void 인증_메일_미리_보기는_MailContentRenderer가_만든_HTML_텍스트와_같다() throws Exception {
        RenderedMail expected = realRenderer().verification(
                "https://gitjoop.test/subscribe/verify?token=sample-verify-token");

        assertThat(body("mail/verify.html", "default")).isEqualTo(expected.html()).isNotBlank();
        assertThat(body("mail/verify.txt", "default")).isEqualTo(expected.text()).isNotBlank();
    }

    @ParameterizedTest
    @EnumSource(AlertType.class)
    void 운영자_알림_미리_보기는_MailContentRenderer가_만든_텍스트와_같다(AlertType type) throws Exception {
        RenderedMail expected = realRenderer().operatorAlert(new SampleViews(site.baseUrl()).alert(type));

        assertThat(body("mail/operator-alert.txt", SampleViews.scenarioName(type)))
                .isEqualTo(expected.text()).isNotBlank();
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
    void 목록_페이지에_모든_주소가_있다() throws Exception {
        mvc.perform(get("/_dev/preview"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/_dev/preview/mail/operator-alert.txt?scenario=ai-cost-limit")));
    }
}
