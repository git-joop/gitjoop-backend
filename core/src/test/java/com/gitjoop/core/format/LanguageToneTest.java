package com.gitjoop.core.format;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-104 (02-architecture.md §6.3 "언어 점"의 표). */
class LanguageToneTest {

    @ParameterizedTest
    @CsvSource({
        "JavaScript, js",
        "TypeScript, ts",
        "HTML, html",
        "Shell, shell",
        "Python, python",
        "Rust, rust",
        "C#, csharp",
        "Go, go",
        "Java, java",
        "C++, cpp",
        "C, c",
        "Kotlin, kotlin",
        "Swift, swift"
    })
    void 표에_있는_언어는_표의_값이다(String language, String tone) {
        assertThat(LanguageTone.of(language)).isEqualTo(tone);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Elixir", "Jupyter Notebook", "CSS", "Objective-C", "java"})
    void 그_밖의_언어는_other다(String language) {
        assertThat(LanguageTone.of(language)).isEqualTo("other");
    }

    @Test
    void 언어가_없으면_null이다() {
        assertThat(LanguageTone.of(null)).isNull();
    }
}
