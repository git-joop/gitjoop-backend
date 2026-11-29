package com.gitjoop.core.view.format;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** introduction.evidence_ids 읽기: JSON 문자열 배열만 받는다 (PR #28 검토). */
class JsonStringsTest {

    @Test
    void JSON_문자열_배열을_읽는다() {
        assertThat(JsonStrings.parseArray("[\"release:v2.0.0\",\"readme\",\"unknown\"]"))
                .containsExactly("release:v2.0.0", "readme", "unknown");
        assertThat(JsonStrings.parseArray(" [ \"a\" , \"b\" ] ")).containsExactly("a", "b");
        assertThat(JsonStrings.parseArray("[]")).isEmpty();
        assertThat(JsonStrings.parseArray("[ ]")).isEmpty();
    }

    @Test
    void 이스케이프를_푼다() {
        assertThat(JsonStrings.parseArray("[\"a\\\"b\",\"c\\\\d\",\"e\\/f\",\"\\uAC00\"]"))
                .containsExactly("a\"b", "c\\d", "e/f", "가");
    }

    @Test
    void 쉼표가_빠지거나_겹치거나_남으면_빈_목록() {
        assertThat(JsonStrings.parseArray("[\"a\" \"b\"]")).as("쉼표 없음").isEmpty();
        assertThat(JsonStrings.parseArray("[\"a\",,\"b\"]")).as("겹친 쉼표").isEmpty();
        assertThat(JsonStrings.parseArray("[,\"a\"]")).as("맨 앞 쉼표").isEmpty();
        assertThat(JsonStrings.parseArray("[\"a\",]")).as("맨 뒤 쉼표").isEmpty();
        assertThat(JsonStrings.parseArray("[,]")).as("쉼표만").isEmpty();
    }

    @Test
    void 문자열이_아니거나_형식이_깨지면_빈_목록() {
        assertThat(JsonStrings.parseArray(null)).isEmpty();
        assertThat(JsonStrings.parseArray("")).isEmpty();
        assertThat(JsonStrings.parseArray("\"readme\"")).as("배열 아님").isEmpty();
        assertThat(JsonStrings.parseArray("[1,\"a\"]")).as("숫자 원소").isEmpty();
        assertThat(JsonStrings.parseArray("[\"a]")).as("닫히지 않은 문자열").isEmpty();
        assertThat(JsonStrings.parseArray("[\"a\\x\"]")).as("JSON에 없는 이스케이프").isEmpty();
    }
}
