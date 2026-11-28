package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.core.view.sample.SampleViews;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 수용 기준: §3의 record가 메일 템플릿에서 ${digest.top10[0].hook} 형태로 읽힌다. */
class MailTemplateRendererTest {

    private final MailTemplateRenderer renderer = new MailTemplateRenderer();
    private final DigestView digest = new SampleViews("https://gitjoop.test").digestFull();
    private final ThemeView theme = new ThemeView(Map.of("accent", "#2f6fed"), Map.of(), "sans", "sans", "깃줍");

    @Test
    void HTML_템플릿에서_record_필드를_이름으로_읽는다() {
        String html = renderer.render("probe/digest.html", Map.of("digest", digest, "theme", theme));

        assertThat(html).contains("<p id=\"hook\">" + digest.top10().getFirst().hook() + "</p>");
        assertThat(html).contains("<p id=\"badge\">신규</p>");
        assertThat(html).contains("<p id=\"accent\">#2f6fed</p>");
    }

    @Test
    void 텍스트_템플릿은_TEXT_모드로_렌더링한다() {
        String text = renderer.render("probe/digest.txt", Map.of("digest", digest));

        assertThat(text).isEqualTo(digest.top10().getFirst().hook() + "\n" + digest.subject() + "\n");
    }

    @Test
    void 메일_자리_표시_템플릿이_모두_렌더링된다() {
        for (String template : new String[] {"mail/daily.html", "mail/daily.txt", "mail/verify.html",
                "mail/verify.txt", "mail/operator-alert.txt"}) {
            assertThat(renderer.render(template, Map.of())).as(template).contains(template);
        }
    }
}
