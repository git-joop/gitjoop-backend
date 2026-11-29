package com.gitjoop.web.fragments;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** web 모듈의 소스 파일(site.css, 템플릿)을 읽는 테스트 도우미. Gradle 테스트의 작업 폴더는 모듈 폴더다. */
final class WebAssets {

    static final Path RESOURCES = Path.of("src/main/resources");
    static final Path SITE_CSS = RESOURCES.resolve("static/site.css");
    static final Path TEMPLATES = RESOURCES.resolve("templates");
    static final Path FRAGMENTS = TEMPLATES.resolve("fragments");

    private WebAssets() {}

    static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String siteCss() {
        return read(SITE_CSS);
    }

    /** CSS 주석을 뺀 site.css. */
    static String siteCssWithoutComments() {
        return siteCss().replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** web 모듈의 모든 템플릿(.html). */
    static List<Path> templates() {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            return files.filter(p -> p.toString().endsWith(".html")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Thymeleaf 주석(<!--/* ... *&#47;-->)과 HTML 주석을 뺀 템플릿 내용. */
    static String templateWithoutComments(Path path) {
        return read(path).replaceAll("(?s)<!--.*?-->", "");
    }
}
