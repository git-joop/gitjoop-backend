package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.AlertSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * FE-004 수용 기준 "Gmail·네이버 메일 폭에서 깨지지 않는다(미리 보기 HTML 파일을 보내 확인)"용 파일을 만든다.
 * 실제 theme.yml과 가짜 데이터(DigestSamples·AlertSamples)로 렌더링한 메일을 {@code mail/build/mail-preview/}에 쓴다.
 * 이 파일을 메일 본문으로 보내거나 브라우저 폭 360px·720px에서 열어 확인한다.
 */
class MailPreviewFilesTest {

    @Test
    void 미리_보기_HTML_파일을_만든다() throws IOException {
        String base = "https://gitjoop.example";
        DigestSamples samples = new DigestSamples(base);
        AlertSamples alerts = new AlertSamples();
        SiteView site = new SiteView("깃줍", base, null, "Resend, Inc.");
        ThemeView theme = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));
        MailTemplateRenderer renderer = new MailTemplateRenderer();
        Path dir = Path.of("build", "mail-preview");
        Files.createDirectories(dir);
        for (String scenario : new String[] {"full", "preview", "small", "empty-handed"}) {
            Map<String, Object> model = Map.of(
                    "digest",
                    samples.digest(scenario),
                    "unsubscribeUrl",
                    base + "/unsubscribe?token=sample",
                    "site",
                    site,
                    "theme",
                    theme);
            Files.writeString(dir.resolve("daily-" + scenario + ".html"), renderer.render("mail/daily.html", model));
            Files.writeString(dir.resolve("daily-" + scenario + ".txt"), renderer.render("mail/daily.txt", model));
        }
        for (boolean hasDigest : new boolean[] {true, false}) {
            Map<String, Object> welcome = new HashMap<>();
            welcome.put("digest", hasDigest ? samples.digestFull() : null);
            welcome.put("unsubscribeUrl", base + "/unsubscribe?token=sample");
            welcome.put("previewMode", false);
            welcome.put("site", site);
            welcome.put("theme", theme);
            String name = hasDigest ? "welcome" : "welcome-no-digest";
            Files.writeString(dir.resolve(name + ".html"), renderer.render("mail/welcome.html", welcome));
            Files.writeString(dir.resolve(name + ".txt"), renderer.render("mail/welcome.txt", welcome));
        }
        Map<String, Object> verify =
                Map.of("verifyUrl", base + "/subscribe/verify?token=sample", "site", site, "theme", theme);
        Files.writeString(dir.resolve("verify.html"), renderer.render("mail/verify.html", verify));
        Files.writeString(dir.resolve("verify.txt"), renderer.render("mail/verify.txt", verify));
        Files.writeString(
                dir.resolve("operator-alert.txt"),
                renderer.render(
                        "mail/operator-alert.txt", Map.of("alert", alerts.alert("collect-failed"), "site", site)));

        assertThat(dir.resolve("daily-full.html")).exists().isNotEmptyFile();
    }
}
