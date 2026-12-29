package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.gitjoop.batch.detail.ChangelogEntries.Entry;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-110(F-052): CHANGELOG 최근 항목 고르기. 규칙은 01-backend-setup.md §5.1 "CHANGELOG 최근 항목"의 표. */
@Execution(ExecutionMode.CONCURRENT)
class ChangelogEntriesTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

    static List<Entry> recent(String changelog) {
        return ChangelogEntries.recent(changelog, TODAY, 14);
    }

    static Entry entry(String version, String date, String body) {
        return new Entry(version, LocalDate.parse(date), body);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '"',
            value = {
                "## [2.1.0] - 2026-12-20 | 2.1.0 | 5",
                "## [3.5.48](https://github.com/o/r/compare/v3.5.47...v3.5.48) (2026-12-18) | 3.5.48 | 7",
                "## [3.5.48](https://o.io/2026-12-24/a_(b)) (2026-12-18) | 3.5.48 | 7",
                "## v2.6.7 — 2026-12-22 | v2.6.7 | 3",
                "## 19.3.0 (December 20, 2026) | 19.3.0 | 5",
                "## 1.2.0 - 20 Dec 2026 | 1.2.0 | 5",
                "## 1.2.0 - 20th DECEMBER 2026 | 1.2.0 | 5",
                "## 1.2.0 (Dec 20 2026) | 1.2.0 | 5",
                "## 1.2.0 (Sept. 1, 2026) Dec 20th, 2026 | | -1",
                "## 1.2.0 2026/12/20 | 1.2.0 | 5",
                "## 1.2.0 2026/12/9 2026-12-20 | | -1",
                "## 1.2.0 2026年12月20日 | 1.2.0 | 5",
                "## 1.2.0 (2026년 12월 20일) | 1.2.0 | 5",
                "## 1.2.0 2026-02-30 2026-12-20 | 1.2.0 | 5",
                "## 2026-12-20 | | 5",
                "## 2026-12-20, Version 22.1.0 (Current) | 22.1.0 | 5",
                "## [Unreleased] - 2026-12-20 | | 5",
                "## pkg@1.0.0-alpha.2 (2026-12-20) | 1.0.0-alpha.2 | 5",
                "## 1.0.0-2026-12-20 | 1.0.0 | 5",
                "# Release v1.2.3 (2026-12-20) | v1.2.3 | 5",
                "###### 1.2.3 2026-12-20 | 1.2.3 | 5",
                "== 1.2.3 (2026-12-20) | 1.2.3 | 5",
                "1.4.0 (2026-12-20) | 1.4.0 | 5",
                "**v1.4.0** - 2026-12-20 | v1.4.0 | 5",
                "**Version 1.4.0 (2026-12-20)** | 1.4.0 | 5",
            })
    void 제목_한_줄에서_판_이름과_날짜를_읽는다(String heading, String version, int age) {
        List<Entry> expected = age < 0 ? List.of() : List.of(new Entry(version, TODAY.minusDays(age), "- 고침"));

        assertThat(recent("# Changelog\n\n" + heading + "\n\n- 고침\n")).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "## 2.1.358",
                "## [Unreleased]",
                "## 2026.12.1",
                "## 2026.12.20",
                "## 1.0.0 (12/20/2026)",
                "## 1.0.0 (20/12/2026)",
                "## 1.0.0 (December 2026)",
                "## 1.0.0 (December 20)",
                "## 1.0.0 (2026-12)",
                "## 1.0.0 (2026-12-32)",
                "## [1.0.0](https://o.io/2026-12-20)",
                "- 1.4.0 (2026-12-20)",
                "* 1.4.0 (2026-12-20)",
                "    1.4.0 (2026-12-20)",
                "1.4.0 버전은 2026-12-20에 나왔어요",
                "| 1.4.0 | 2026-12-20 |"
            })
    void 날짜를_읽을_수_없거나_제목이_아닌_줄은_항목이_되지_않는다(String line) {
        assertThat(recent(line + "\n\n- 고침 2026-12-24\n")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Released on 2026-12-17.",
                "Date: 2026-12-17",
                "_2026-12-17_",
                "**Release date:** December 17, 2026"
            })
    void 제목에_날짜가_없으면_다음_첫_줄이_날짜뿐일_때만_그_줄에서_읽는다(String dateLine) {
        assertThat(recent("## 0.14.0\n\n" + dateLine + "\n\n- 고침\n"))
                .containsExactly(entry("0.14.0", "2026-12-17", "- 고침"));
        assertThat(recent("## 0.14.0\n\n- 고침\n\n" + dateLine + "\n")).isEmpty();
        assertThat(recent("## 0.14.0\n\n" + dateLine + " 고침\n")).isEmpty();
        assertThat(recent("## 소개\n\n" + dateLine + "\n\n- 고침\n")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"==================", "---", "~~~~~~~~~~~~~~~~~~"})
    void 밑줄_제목도_읽고_밑줄은_본문이_아니다(String underline) {
        assertThat(recent("1.4.0 (2026-12-20)\n" + underline + "\n\n  * 고침\n"))
                .containsExactly(entry("1.4.0", "2026-12-20", "  * 고침"));
    }

    @Test
    void 위아래에_줄을_그은_제목도_읽는다() {
        String line = "=".repeat(24);

        assertThat(recent("- 앞\n" + line + "\nRelease on Dec 20, 2026\n" + line + "\n- 고침\n"))
                .containsExactly(entry(null, "2026-12-20", "- 고침"));
    }

    @Test
    void 구분선_바로_위의_본문_줄은_제목이_아니다() {
        assertThat(recent("## 1.1.0 (2026-12-20)\n- since 2026-12-24\n---\n고침 2026-12-23\n---\n끝"))
                .containsExactly(entry("1.1.0", "2026-12-20", "- since 2026-12-24\n---\n고침 2026-12-23\n---\n끝"));
    }

    @Test
    void 기준_날짜부터_14일_전까지만_남기고_15일_전과_미래는_뺀다() {
        String changelog = """
                ## 1.4.0 (2026-12-26)
                - 미래
                ## 1.3.0 (2026-12-25)
                - 오늘
                ## 1.2.0 (2026-12-11)
                - 14일 전
                ## 1.1.0 (2026-12-10)
                - 15일 전
                """;

        assertThat(recent(changelog))
                .containsExactly(entry("1.3.0", "2026-12-25", "- 오늘"), entry("1.2.0", "2026-12-11", "- 14일 전"));
    }

    @Test
    void 소제목과_본문_속_날짜는_새_항목이_되지_않는다() {
        String body = "### Fixed\n- since 2026-12-24 글\n\nsince 2026-12-24\n#### 1.0.9 고침";

        assertThat(recent("## 1.1.0 (2026-12-20)\n\n" + body + "\n\n## 1.0.0\n- 날짜 없음\n"))
                .containsExactly(entry("1.1.0", "2026-12-20", body));
    }

    @ParameterizedTest
    @ValueSource(strings = {"```", "~~~", "````md", "  ```"})
    void 코드_블록_안의_제목은_항목이_아니다(String fence) {
        String close = fence.replace("md", "");
        String block = fence + "\n# 1.0.0 (2026-12-20)\n``\n" + close;

        assertThat(recent(block + "\n")).isEmpty();
        assertThat(recent("## 1.1.0 (2026-12-21)\n예시\n" + block + "\n\n## 1.0.1 (2026-12-19)\n- 다음\n"))
                .containsExactly(entry("1.1.0", "2026-12-21", "예시\n" + block), entry("1.0.1", "2026-12-19", "- 다음"));
    }

    @Test
    void 더_높은_단계의_제목에서_항목이_끝난다() {
        assertThat(recent("## 1.1.0 (2026-12-20)\n- 고침\n## 메모\n- 같은 단계\n# 옛 기록\n- 밖\n"))
                .containsExactly(entry("1.1.0", "2026-12-20", "- 고침\n## 메모\n- 같은 단계"));
    }

    @Test
    void 본문이_빈_항목은_빼고_파일이_없으면_빈_목록이다() {
        assertThat(recent("## 1.1.0 (2026-12-20)\n\n---\n\n## 1.0.0 (2026-12-19)"))
                .isEmpty();
        assertThat(recent("")).isEmpty();
        assertThat(recent(null)).isEmpty();
    }

    @Test
    void 판_이름이_50자를_넘으면_판_이름이_없다() {
        String fifty = "1.0.0-" + "a".repeat(44);

        assertThat(recent("## " + fifty + " (2026-12-20)\r\n- 고침\r\n## " + fifty + "a (2026-12-20)\r\n- 고침"))
                .containsExactly(entry(fifty, "2026-12-20", "- 고침"), entry(null, "2026-12-20", "- 고침"));
    }

    /** 되돌아가기 폭발이나 스택 넘침이 있으면 제한 시간을 넘기거나 오류가 난다. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "1.", "](", "[a](b", "a@", "2026-", "2026 ", "Dec ", "20 Dec ", "a1", " ", "#", "=", "~", "`", "**"
            })
    void 아주_긴_줄과_이상한_입력도_금방_읽는다(String piece) {
        String longLine = piece.repeat(1_000_000 / piece.length());
        String heading = piece.repeat(980 / piece.length());
        String manyHeadings = ("## " + heading + "\n" + heading + "\n").repeat(500);
        String changelog = "## 1.1.0 (2026-12-20)\n- 고침\n\n## " + longLine + "\n" + longLine + "\n" + manyHeadings;

        List<Entry> entries = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> recent(changelog));

        assertThat(entries).first().satisfies(e -> {
            assertThat(e.version()).isEqualTo("1.1.0");
            assertThat(e.body()).startsWith("- 고침");
        });
    }
}
