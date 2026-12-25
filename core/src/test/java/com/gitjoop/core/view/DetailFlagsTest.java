package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FE-007 (gitjoop-docs#187): 자세한 분석 템플릿이 enum 비교·or 대신 쓰는 불리언 (06-code-rules.md FS-1). */
class DetailFlagsTest {

    @ParameterizedTest
    @CsvSource({"BOLD, true, false, false", "CODE, false, true, false", "TEXT, false, false, true"})
    void 조각_종류마다_하나만_참이다(InlineKind kind, boolean bold, boolean code, boolean plain) {
        InlineSpan span = new InlineSpan(kind, "글자");

        assertThat(span.bold()).isEqualTo(bold);
        assertThat(span.code()).isEqualTo(code);
        assertThat(span.plain()).isEqualTo(plain);
    }

    @Test
    void hasDetail은_새_형식이나_줄글_중_하나라도_있으면_참이다() {
        DetailView view =
                new DetailView(1, List.of(new DetailSectionView("a:1", "1", "제목", List.of(), List.of(), List.of())));

        assertThat(card(null, null).hasDetail()).isFalse();
        assertThat(card("줄글", null).hasDetail()).isTrue();
        assertThat(card(null, view).hasDetail()).isTrue();
        assertThat(card("줄글", view).hasDetail()).isTrue();
    }

    private static RepoCardView card(String detail, DetailView detailView) {
        return new RepoCardView(
                CardKind.FULL,
                "owner/name",
                "https://github.com/owner/name",
                "owner--name",
                "https://gitjoop.example/archive/2026-12-03#owner--name",
                null,
                1,
                "1위",
                null,
                null,
                MoleFace.CHEERING,
                null,
                "+1,234",
                "5,678",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                detail,
                detailView);
    }
}
