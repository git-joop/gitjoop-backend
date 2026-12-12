package com.gitjoop.core.theme;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.view.ThemeView;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;

/** BE-045: 컨텍스트의 ThemeView 큰 제목·고정폭 글꼴 값이 theme.yml 값과 같다. */
class ThemeConfigurationTest {

    private final GitjoopProperties properties = new Binder(
                    new MapConfigurationPropertySource(Map.of("gitjoop.public-base-url", "http://localhost")))
            .bindOrCreate("gitjoop", GitjoopProperties.class);

    @Test
    void 컨텍스트의_글꼴_값이_theme_yml과_같다() {
        ThemeView file = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));

        new ApplicationContextRunner()
                .withBean(GitjoopProperties.class, () -> properties)
                .withUserConfiguration(ThemeConfiguration.class)
                .run(context -> {
                    ThemeView theme = context.getBean(ThemeView.class);
                    assertThat(theme.fontDisplay())
                            .isEqualTo(file.fontDisplay())
                            .startsWith("Jua, ");
                    assertThat(theme.fontMono()).isEqualTo(file.fontMono()).startsWith("'JetBrains Mono', ");
                    assertThat(theme.fontMailMono())
                            .isEqualTo(file.fontMailMono())
                            .startsWith("ui-monospace, ");
                });
    }
}
