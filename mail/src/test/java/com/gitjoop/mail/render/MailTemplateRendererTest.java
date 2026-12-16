package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.AlertSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 수용 기준: §3의 record가 메일 템플릿에서 ${digest.newRepos[0].hook} 형태로 읽힌다. */
class MailTemplateRendererTest {

    private final MailTemplateRenderer renderer = new MailTemplateRenderer();
    private final DigestView digest = new DigestSamples("https://gitjoop.test").digestFull();
    private final ThemeView theme =
            new ThemeView(Map.of("accent", "#2f6fed"), Map.of(), "sans", "sans", "mono", "sans", "mono", "깃줍");

    @Test
    void HTML_템플릿에서_record_필드를_이름으로_읽는다() {
        String html = renderer.render("probe/digest.html", Map.of("digest", digest, "theme", theme));

        assertThat(html)
                .contains("<p id=\"hook\">" + digest.newRepos().getFirst().hook() + "</p>");
        assertThat(html).contains("<p id=\"rank\">" + digest.newRepos().get(2).rankLabel() + "</p>");
        assertThat(html).contains("<p id=\"accent\">#2f6fed</p>");
    }

    @Test
    void 텍스트_템플릿은_TEXT_모드로_렌더링한다() {
        String text = renderer.render("probe/digest.txt", Map.of("digest", digest));

        assertThat(text).isEqualTo(digest.newRepos().getFirst().hook() + "\n" + digest.subject() + "\n");
    }

    @Test
    void 메일_템플릿이_모두_렌더링된다() {
        SiteView site = new SiteView("깃줍", "https://gitjoop.test", null, "Resend, Inc.");
        Map<String, Object> daily = Map.of(
                "digest",
                digest,
                "unsubscribeUrl",
                "https://gitjoop.test/unsubscribe?token=t",
                "site",
                site,
                "theme",
                theme);
        Map<String, Object> verify =
                Map.of("verifyUrl", "https://gitjoop.test/subscribe/verify?token=v", "site", site, "theme", theme);
        Map<String, Object> alert = Map.of("alert", new AlertSamples().alert("collect-failed"), "site", site);
        assertThat(renderer.render("mail/daily.html", daily)).contains(digest.preheader());
        assertThat(renderer.render("mail/daily.txt", daily)).contains(digest.dateLabel());
        assertThat(renderer.render("mail/verify.html", verify)).contains("구독 인증");
        assertThat(renderer.render("mail/verify.txt", verify)).contains("구독 인증");
        assertThat(renderer.render("mail/operator-alert.txt", alert)).contains("수집 실패");
    }
}
