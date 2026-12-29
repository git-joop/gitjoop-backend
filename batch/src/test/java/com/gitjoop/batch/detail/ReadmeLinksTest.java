package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-121: README는 바깥 입력이라, 링크 모양만 되풀이한 긴 글에서도 금방 끝나야 한다. */
@Execution(ExecutionMode.CONCURRENT)
class ReadmeLinksTest {

    static final int LENGTH = 5_000_000;
    /** 보통 1초 안팎이다. 느린 기계에서도 흔들리지 않게 넉넉히 둔다. */
    static final Duration LIMIT = Duration.ofSeconds(10);

    @ParameterizedTest
    @ValueSource(strings = {"link:", "](", "[a\n", "href=", "<a", "https://github.com/"})
    void 링크_모양만_되풀이한_긴_README도_금방_끝난다(String part) {
        String readme = part.repeat(LENGTH / part.length());

        assertTimeoutPreemptively(LIMIT, () -> ReadmeLinks.paths(readme, "octo", "cat"));
    }

    @Test
    void link_표시가_이어져도_마지막_주소를_읽는다() {
        assertThat(ReadmeLinks.paths("link:link:docs/faq.adoc[FAQ]", "octo", "cat"))
                .containsExactly("docs/faq.adoc");
    }
}
