package com.gitjoop.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** B-16: 코드 레포 루트 CLAUDE.md가 있고 200줄 이하인지 본다. 내용은 검토가 본다 (DEC-36, gitjoop-docs#155). */
class AgentGuideRulesTest {

    static final Path GUIDE = Path.of("..", "CLAUDE.md");
    static final int MAX_LINES = 200;
    static final String HOW_TO_FIX =
            "꼭 필요한 내용만 남기고, gitjoop-docs에 있는 규칙은 옮겨 적지 말고 위치만 가리키세요." + " (design/06-code-rules.md B-16)";

    @Test
    void 코드_레포_CLAUDE_md는_있고_200줄까지다() throws IOException {
        assertThat(check(GUIDE)).isEmpty();
    }

    @Test
    void 줄_201개_예시는_B16에_걸린다() {
        assertThat(lineViolation("줄\n".repeat(201))).hasValue("[B-16] 코드 레포 CLAUDE.md가 201줄입니다(200줄까지). " + HOW_TO_FIX);
    }

    @Test
    void 마지막_줄바꿈_없는_줄_201개_예시도_B16에_걸린다() {
        assertThat(lineViolation("줄\n".repeat(200) + "줄"))
                .hasValue("[B-16] 코드 레포 CLAUDE.md가 201줄입니다(200줄까지). " + HOW_TO_FIX);
    }

    @Test
    void 줄_200개_예시는_통과한다() {
        assertThat(lineViolation("줄\n".repeat(200))).isEmpty();
    }

    @Test
    void 파일_없음_예시는_B16에_걸린다(@TempDir Path dir) throws IOException {
        assertThat(check(dir.resolve("CLAUDE.md"))).hasValue("[B-16] 코드 레포 CLAUDE.md가 없습니다(200줄까지). " + HOW_TO_FIX);
    }

    static Optional<String> check(Path guide) throws IOException {
        if (!Files.isRegularFile(guide)) {
            return Optional.of("[B-16] 코드 레포 CLAUDE.md가 없습니다(200줄까지). " + HOW_TO_FIX);
        }
        return lineViolation(Files.readString(guide));
    }

    static Optional<String> lineViolation(String guide) {
        long lines = guide.lines().count();
        if (lines <= MAX_LINES) {
            return Optional.empty();
        }
        return Optional.of("[B-16] 코드 레포 CLAUDE.md가 " + lines + "줄입니다(200줄까지). " + HOW_TO_FIX);
    }
}
