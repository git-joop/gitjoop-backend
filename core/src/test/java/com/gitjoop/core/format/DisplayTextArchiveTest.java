package com.gitjoop.core.format;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.view.TileView;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** BE-071 수용 기준: 레포 아카이브 표시 문구(04-ui-design.md §5.2·§8.3)와 글자 타일(02-architecture.md §6.7). */
class DisplayTextArchiveTest {

    @Test
    void 연월일_월일_레포_수() {
        assertThat(DisplayText.fullDateLabel(LocalDate.of(2026, 12, 9))).isEqualTo("2026년 12월 9일");
        assertThat(DisplayText.fullDateLabel(LocalDate.of(2027, 1, 31))).isEqualTo("2027년 1월 31일");
        assertThat(DisplayText.monthDayLabel(LocalDate.of(2026, 12, 9))).isEqualTo("12월 9일");
        assertThat(DisplayText.repoCount(42)).isEqualTo("저장소 42개");
        assertThat(DisplayText.repoCount(0)).isEqualTo("저장소 0개");
    }

    @Test
    void 분류_이름과_코드() {
        assertThat(Arrays.stream(DescriptionCategory.values()).map(DisplayText::categoryLabel))
                .containsExactly("AI·LLM", "문서·글", "사진·미디어", "개발 도구", "자동화", "보안·암호", "협업", "기타");
        assertThat(Arrays.stream(DescriptionCategory.values()).map(DisplayText::categoryCode))
                .containsExactly("ai-llm", "docs", "media", "dev-tools", "automation", "security", "collab", "other");
    }

    @Test
    void 타일은_owner_첫_글자_대문자다() {
        for (String owner : new String[] {"octo", "Octo", "browser-use", "a", "z", "microsoft", "vercel", "x-y_z.9"}) {
            assertThat(DisplayText.tile(owner, null).letter())
                    .as(owner)
                    .isEqualTo(owner.substring(0, 1).toUpperCase(Locale.ROOT));
        }
        assertThat(DisplayText.tile("octo", DescriptionCategory.DOCS)).isEqualTo(new TileView("O", "docs"));
        assertThat(DisplayText.tile("Octo", null)).isEqualTo(DisplayText.tile("octo", null));
        assertThat(DisplayText.tile("a", null)).isEqualTo(new TileView("A", "other"));
    }

    @Test
    void 타일의_분류는_분류_코드이고_분류가_없으면_other다() {
        assertThat(Arrays.stream(DescriptionCategory.values())
                        .map(c -> DisplayText.tile("octo", c).category()))
                .containsExactly("ai-llm", "docs", "media", "dev-tools", "automation", "security", "collab", "other");
        assertThat(DisplayText.tile("octo", null).category()).isEqualTo("other");
    }
}
