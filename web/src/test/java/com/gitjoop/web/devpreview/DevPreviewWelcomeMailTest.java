package com.gitjoop.web.devpreview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.core.view.sample.SampleViews;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.render.RenderedMail;
import com.gitjoop.web.WebSliceTest;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** BE-047: 미리 보기에 환영 메일(시나리오 latest·empty·preview-mode)이 있고, 본문은 실제 렌더러가 같은 값으로 만든 것과 같다. */
@WebSliceTest
@ActiveProfiles("local")
class DevPreviewWelcomeMailTest {

    static final String UNSUBSCRIBE_URL = "https://gitjoop.test/unsubscribe?token=sample-unsubscribe-token";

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

    @Test
    void 환영_메일_HTML과_텍스트에_세_시나리오가_있다() {
        assertThat(controller.scenarios().get("mail/welcome.html")).containsExactly("latest", "empty", "preview-mode");
        assertThat(controller.scenarios().get("mail/welcome.txt")).containsExactly("latest", "empty", "preview-mode");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"latest, full, false", "empty, , false", "preview-mode, preview, true"})
    void 환영_메일_미리_보기는_MailContentRenderer가_만든_HTML_텍스트와_같다(String scenario, String digestScenario, boolean previewMode)
            throws Exception {
        DigestView digest = digestScenario == null ? null : new SampleViews(site.baseUrl()).digest(digestScenario);
        RenderedMail expected =
                new MailContentRenderer(templateRenderer, site, theme).welcome(digest, UNSUBSCRIBE_URL, previewMode);

        assertThat(body("mail/welcome.html", scenario))
                .isEqualTo(expected.html())
                .contains("구독을 환영해요");
        assertThat(body("mail/welcome.txt", scenario))
                .isEqualTo(expected.text())
                .contains("구독해 주셔서 고마워요.");
    }
}
