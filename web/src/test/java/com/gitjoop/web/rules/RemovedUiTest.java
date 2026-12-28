package com.gitjoop.web.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** FE-056: 땅굴 모양(DEC-44) 뒤로 쓰지 않아 지운 토큰·클래스·인자가 web·mail·core의 운영 코드에 다시 생기지 않는다. */
class RemovedUiTest {

    static final Pattern REMOVED =
            Pattern.compile("star-text|mascot-bg|tile-[1-4]|on-tile-|logo-plate|mascot__img|burrow=true|--radius-lg");

    static final Pattern TEXT_FILE = Pattern.compile(".*\\.(java|html|txt|css|js|yml|yaml|properties|sql|json)");

    @ParameterizedTest
    @ValueSource(strings = {"web", "mail", "core"})
    void 지운_이름이_운영_코드에_없다(String module) throws IOException {
        List<Path> sources;
        try (Stream<Path> files = Files.walk(Path.of("..", module, "src", "main"))) {
            sources = files.filter(Files::isRegularFile)
                    .filter(p -> TEXT_FILE.matcher(p.getFileName().toString()).matches())
                    .toList();
        }
        assertThat(sources).isNotEmpty();
        for (Path source : sources) {
            assertThat(removed(Files.readString(source, StandardCharsets.UTF_8)))
                    .as(source.toString())
                    .isEmpty();
        }
    }

    @Test
    void 지운_이름을_다시_쓰면_잡는다() {
        assertThat(removed("""
                star-text: "#8a5300"
                .a { background: var(--mascot-bg); color: var(--on-tile-1); border-color: var(--tile-4); }
                .logo-plate, .mascot__img { border-radius: var(--radius-lg); }
                ~{fragments/header :: header(burrow=true)}
                """))
                .containsExactly(
                        "star-text",
                        "mascot-bg",
                        "on-tile-",
                        "tile-4",
                        "logo-plate",
                        "mascot__img",
                        "--radius-lg",
                        "burrow=true");
        assertThat(removed(".tile { color: var(--on-paper); } .burrow { --text: var(--ink); }"))
                .isEmpty();
    }

    static List<String> removed(String text) {
        return REMOVED.matcher(text).results().map(MatchResult::group).toList();
    }
}
