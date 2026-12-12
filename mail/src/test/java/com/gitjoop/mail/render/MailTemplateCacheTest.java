package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * 수용 기준: spring.thymeleaf.cache=false이면 같은 렌더러로 두 번 렌더링하는 사이에 템플릿 파일이 바뀌면
 * 두 번째 결과에 반영된다. true(기본)이면 캐시를 쓴다.
 * 바꿀 수 있는 템플릿 파일을 쓰려고 임시 폴더를 클래스패스(스레드 컨텍스트 클래스로더)에 올린다.
 */
class MailTemplateCacheTest {

    private static final String TEMPLATE = "cachetest/probe.txt";

    @TempDir
    Path root;

    private String renderTwiceChangingFile(MailTemplateRenderer renderer) throws Exception {
        Path file = root.resolve("templates/" + TEMPLATE);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "첫 번째");
        return withClasspath(() -> {
            String first = renderer.render(TEMPLATE, Map.of());
            try {
                Files.writeString(file, "두 번째");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return first + "/" + renderer.render(TEMPLATE, Map.of());
        });
    }

    private <T> T withClasspath(Supplier<T> action) throws Exception {
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        try (URLClassLoader loader = new URLClassLoader(new URL[] {root.toUri().toURL()}, original)) {
            thread.setContextClassLoader(loader);
            return action.get();
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    @Test
    void 캐시를_끄면_바뀐_템플릿이_반영된다() throws Exception {
        assertThat(renderTwiceChangingFile(new MailTemplateRenderer(false))).isEqualTo("첫 번째/두 번째");
    }

    @Test
    void 캐시를_켜면_처음_읽은_템플릿을_쓴다() throws Exception {
        assertThat(renderTwiceChangingFile(new MailTemplateRenderer(true))).isEqualTo("첫 번째/첫 번째");
    }

    @Test
    void 빈은_spring_thymeleaf_cache_설정을_따르고_기본은_켜짐이다() {
        ApplicationContextRunner runner =
                new ApplicationContextRunner().withUserConfiguration(MailTemplateRenderer.class);
        runner.withPropertyValues("spring.thymeleaf.cache=false")
                .run(context -> assertThat(renderTwiceChangingFile(context.getBean(MailTemplateRenderer.class)))
                        .isEqualTo("첫 번째/두 번째"));
        runner.run(context -> assertThat(renderTwiceChangingFile(context.getBean(MailTemplateRenderer.class)))
                .isEqualTo("첫 번째/첫 번째"));
    }
}
