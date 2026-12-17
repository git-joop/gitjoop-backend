package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** FE-038 수용 기준: 첫 화면 레포의 작은 글자 줄은 언어·총 스타·오늘 받은 스타 중 하나라도 있을 때만 있다 (02-architecture.md §6.3). */
class HomeRepoViewTest {

    @Test
    void 언어와_스타가_모두_없으면_작은_글자_줄이_없다() {
        assertThat(repo(null, null, null).hasMeta()).isFalse();
    }

    @Test
    void 하나만_있어도_작은_글자_줄이_있다() {
        assertThat(repo("Rust", null, null).hasMeta()).isTrue();
        assertThat(repo(null, "71.2k", null).hasMeta()).isTrue();
        assertThat(repo(null, null, "+753").hasMeta()).isTrue();
    }

    private static HomeRepoView repo(
            @Nullable String language, @Nullable String totalStars, @Nullable String todayStars) {
        return new HomeRepoView(
                4,
                false,
                "4위",
                "mole-01-basic",
                "",
                "제목",
                "https://gitjoop.test/archive/2026-11-25#acme--x",
                "acme",
                "x",
                "https://github.com/acme/x",
                language,
                language == null ? null : "rust",
                totalStars,
                todayStars);
    }
}
