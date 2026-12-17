package com.gitjoop.core.format;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.view.InlineKind;
import com.gitjoop.core.view.InlineSpan;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 수용 기준: 문단의 꾸밈 표시를 조각으로 나눈다 (BE-044, 02-architecture.md §6.6 ⑤). */
class InlineMarksTest {

    private static InlineSpan text(String s) {
        return new InlineSpan(InlineKind.TEXT, s);
    }

    private static InlineSpan bold(String s) {
        return new InlineSpan(InlineKind.BOLD, s);
    }

    private static InlineSpan code(String s) {
        return new InlineSpan(InlineKind.CODE, s);
    }

    @Test
    void 명령어와_굵게를_나누고_사이_글자는_TEXT다() {
        assertThat(InlineMarks.parse("`npm i` 뒤 **v2.0** 실행"))
                .containsExactly(code("npm i"), text(" 뒤 "), bold("v2.0"), text(" 실행"));
    }

    @Test
    void 짝이_없는_굵게_표시는_글자다() {
        assertThat(InlineMarks.parse("a ** b")).containsExactly(text("a ** b"));
    }

    @Test
    void 사이가_빈_굵게_표시는_글자다() {
        assertThat(InlineMarks.parse("****")).containsExactly(text("****"));
    }

    @Test
    void 사이가_빈_명령어_표시는_글자다() {
        assertThat(InlineMarks.parse("``")).containsExactly(text("``"));
    }

    @Test
    void 바로_붙은_백틱은_짝이_아니라_글자이고_그_백틱부터_다시_찾는다() {
        assertThat(InlineMarks.parse("``x`")).containsExactly(text("`"), code("x"));
        assertThat(InlineMarks.parse("``code``")).containsExactly(text("`"), code("code"), text("`"));
    }

    @Test
    void 굵게_안의_백틱은_글자이고_남은_백틱도_글자다() {
        assertThat(InlineMarks.parse("**a`b**`")).containsExactly(bold("a`b"), text("`"));
    }

    @Test
    void 명령어_안의_굵게_표시는_글자다() {
        assertThat(InlineMarks.parse("`a**b`")).containsExactly(code("a**b"));
    }

    @Test
    void HTML은_글자_그대로_TEXT다() {
        assertThat(InlineMarks.parse("<script>x</script>")).containsExactly(text("<script>x</script>"));
    }

    @Test
    void 빈_문자열과_null은_빈_목록이다() {
        assertThat(InlineMarks.parse("")).isEmpty();
        assertThat(InlineMarks.parse(null)).isEmpty();
    }

    @Test
    void 이웃한_TEXT는_합치고_빈_TEXT는_만들지_않는다() {
        List<InlineSpan> spans = InlineMarks.parse("**a**`b`x ** y");

        assertThat(spans).containsExactly(bold("a"), code("b"), text("x ** y"));
    }

    /** BE-101: 글자 그대로 보여 주는 칸은 꾸밈 기호를 짝과 상관없이 모두 지운다 (02-architecture.md §6.3). */
    @ParameterizedTest
    @CsvSource({
        "OpenAI가 엄선한 **Codex** 플러그인 예제 모음이에요.,OpenAI가 엄선한 Codex 플러그인 예제 모음이에요.",
        "`npm i` 뒤 **v2.0** 실행,npm i 뒤 v2.0 실행",
        "a ** b,a  b",
        "a ` b,a  b",
        "기호 없는 글 * _ <b> #,기호 없는 글 * _ <b> #",
    })
    void strip은_꾸밈_기호만_모두_지운다(String text, String expected) {
        assertThat(InlineMarks.strip(text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "****", "``", "** ` `"})
    void strip은_지운_뒤_비거나_공백만_남으면_null이다(String text) {
        assertThat(InlineMarks.strip(text)).isNull();
    }
}
