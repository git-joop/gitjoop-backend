package com.gitjoop.acceptance.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * TE-020: 관리 포트 요청(받은 포트 정하기)은 {@link AcceptanceTest}의 도우미 한 곳에만 둔다. {@code app/src/test/java} 아래
 * {@code .java} 파일 중 {@code acceptance/support} 밖 파일에 {@code setLocalPort(}·{@code setServerPort(}가 있으면 실패한다.
 * 검사에서 빼는 파일은 없다.
 */
class AdminPortRequestGuardTest {

    static final Path TEST_SOURCES = Path.of("src", "test", "java");
    static final Path SUPPORT = Path.of("com", "gitjoop", "acceptance", "support");
    static final List<String> PORT_SETTERS = List.of("setLocalPort(", "setServerPort(");
    static final String HOW_TO_FIX =
            "관리 포트 요청은 AcceptanceTest의 onAdminPort()·getOnAdminPort·postOnAdminPort·postOnAdminPortWithOrigin을 쓰세요."
                    + " (TE-020, gitjoop-docs#108)";

    @Test
    void 관리_포트는_support_밖에서_직접_정하지_않는다() throws IOException {
        assertThat(TEST_SOURCES.resolve(SUPPORT).resolve("AcceptanceTest.java"))
                .as("검사 대상 폴더를 읽는다")
                .isRegularFile();
        assertThat(check(TEST_SOURCES)).isEmpty();
    }

    @Test
    void support_밖_파일에_setLocalPort가_있으면_그_파일_경로를_적고_실패한다(@TempDir Path root) throws IOException {
        Path file = write(
                root,
                Path.of("com", "gitjoop", "acceptance", "admin", "SomeAcceptanceTest.java"),
                "request.setLocalPort(9090);");

        assertThat(check(root))
                .hasValueSatisfying(message -> assertThat(message)
                        .contains(root.relativize(file).toString())
                        .contains(HOW_TO_FIX));
    }

    @Test
    void support_밖_파일에_setServerPort가_있어도_실패한다(@TempDir Path root) throws IOException {
        Path file = write(root, Path.of("com", "gitjoop", "admin", "SomeTest.java"), "request.setServerPort(9090);");

        assertThat(check(root))
                .hasValueSatisfying(message ->
                        assertThat(message).contains(root.relativize(file).toString()));
    }

    @Test
    void support_안_파일의_포트_설정은_통과한다(@TempDir Path root) throws IOException {
        write(root, SUPPORT.resolve("Helper.java"), "request.setLocalPort(9090);\nrequest.setServerPort(9090);");

        assertThat(check(root)).isEmpty();
    }

    static Optional<String> check(Path root) throws IOException {
        List<String> violations;
        try (Stream<Path> files = Files.walk(root)) {
            violations = files.filter(Files::isRegularFile)
                    .filter(file -> file.toString().endsWith(".java"))
                    .filter(file -> !root.relativize(file).startsWith(SUPPORT))
                    .filter(AdminPortRequestGuardTest::setsPort)
                    .map(file -> root.relativize(file).toString())
                    .sorted()
                    .toList();
        }
        if (violations.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("[TE-020] acceptance/support 밖에서 관리 포트를 직접 정합니다(setLocalPort·setServerPort): "
                + String.join(", ", violations) + ". " + HOW_TO_FIX);
    }

    private static boolean setsPort(Path file) {
        try {
            String source = Files.readString(file);
            return PORT_SETTERS.stream().anyMatch(source::contains);
        } catch (IOException e) {
            throw new IllegalStateException("읽지 못함: " + file, e);
        }
    }

    private static Path write(Path root, Path relative, String body) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "class Example {\n" + body + "\n}\n");
        return file;
    }
}
