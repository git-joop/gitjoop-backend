package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextChangesTest {

    @Test
    void README_바뀐_부분은_지운_줄과_더한_줄이다() {
        String diff = TextChanges.readmeDiff("# 제목\n설치\n옛 설명\n끝", "# 제목\n설치\n새 설명\n끝\n더한 줄");

        assertThat(diff).contains("-옛 설명", "+새 설명", "+더한 줄").doesNotContain("-설치");
    }

    @Test
    void README가_같으면_null() {
        assertThat(TextChanges.readmeDiff("a\nb", "a\nb")).isNull();
        assertThat(TextChanges.readmeDiff("a\r\nb", "a\nb")).isNull();
    }

    @Test
    void CHANGELOG_추가분은_새로_들어간_줄이다() {
        String before = "# Changelog\n\n## 1.0.0\n- 처음";
        String after = "# Changelog\n\n## 1.1.0\n- 빨라짐\n\n## 1.0.0\n- 처음";

        assertThat(TextChanges.changelogAdded(before, after)).isNotNull();
        assertThat(TextChanges.changelogAdded(before, after).strip()).isEqualTo("## 1.1.0\n- 빨라짐");
    }

    @Test
    void CHANGELOG에서_지우기만_했거나_같으면_null() {
        assertThat(TextChanges.changelogAdded("a\nb\nc", "a\nc")).isNull();
        assertThat(TextChanges.changelogAdded("a", "a")).isNull();
    }
}
