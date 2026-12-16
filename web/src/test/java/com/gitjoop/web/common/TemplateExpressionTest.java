package com.gitjoop.web.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.web.WebSliceTest;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

/** 수용 기준: §3의 record가 웹 템플릿에서 ${digest.newRepos[0].hook} 형태로 읽힌다 (웹 화면용 엔진). */
@WebSliceTest
class TemplateExpressionTest {

    @Autowired
    ITemplateEngine engine;

    @Autowired
    ThemeView theme;

    @Test
    void record_필드를_이름으로_읽는다() {
        DigestView digest = new DigestSamples("https://gitjoop.test").digestFull();

        String html =
                engine.process("probe/digest", new Context(Locale.KOREAN, Map.of("digest", digest, "theme", theme)));

        assertThat(html)
                .contains("<p id=\"hook\">" + digest.newRepos().getFirst().hook() + "</p>");
        assertThat(html).contains("<p id=\"kind\">SHORT</p>");
        assertThat(html).doesNotContain("숨겨져야 함");
        assertThat(html).contains("<p id=\"accent\">" + theme.light().get("accent") + "</p>");
    }
}
