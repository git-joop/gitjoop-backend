package com.gitjoop.core.format;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.view.TileView;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** BE-071 수용 기준: 레포 아카이브 표시 문구(04-ui-design.md §5.2·§8.3)와 타일 색(02-architecture.md §6.7). */
class DisplayTextArchiveTest {

    @Test
    void 연월일_월일_레포_수() {
        assertThat(DisplayText.fullDateLabel(LocalDate.of(2026, 12, 9))).isEqualTo("2026년 12월 9일");
        assertThat(DisplayText.fullDateLabel(LocalDate.of(2027, 1, 31))).isEqualTo("2027년 1월 31일");
        assertThat(DisplayText.monthDayLabel(LocalDate.of(2026, 12, 9))).isEqualTo("12월 9일");
        assertThat(DisplayText.repoCount(42)).isEqualTo("레포 42개");
        assertThat(DisplayText.repoCount(0)).isEqualTo("레포 0개");
    }

    @Test
    void 분류_이름과_코드() {
        assertThat(Arrays.stream(DescriptionCategory.values()).map(DisplayText::categoryLabel))
                .containsExactly("AI·LLM", "문서·글", "사진·미디어", "개발 도구", "자동화", "보안·암호", "협업", "기타");
        assertThat(Arrays.stream(DescriptionCategory.values()).map(DisplayText::categoryCode))
                .containsExactly("ai-llm", "docs", "media", "dev-tools", "automation", "security", "collab", "other");
    }

    /** 02 §6.7: owner 소문자의 각 글자 c에 대해 h = h × 31 + c(32비트 부호 없음), mod 4 + 1. */
    private static int expectedTone(String owner) {
        long h = 0;
        for (char c : owner.toLowerCase(Locale.ROOT).toCharArray()) {
            h = (h * 31 + c) & 0xFFFF_FFFFL;
        }
        return (int) (h % 4) + 1;
    }

    @Test
    void 타일은_owner_첫_글자_대문자와_해시_색이다() {
        for (String owner : new String[] {"octo", "Octo", "browser-use", "a", "z", "microsoft", "vercel", "x-y_z.9"}) {
            TileView tile = DisplayText.tile(owner);
            assertThat(tile.tone()).as(owner).isEqualTo(expectedTone(owner)).isBetween(1, 4);
            assertThat(tile.letter()).as(owner).isEqualTo(owner.substring(0, 1).toUpperCase(Locale.ROOT));
        }
        assertThat(DisplayText.tile("octo")).isEqualTo(new TileView("O", 4));
        assertThat(DisplayText.tile("Octo")).isEqualTo(DisplayText.tile("octo"));
        assertThat(DisplayText.tile("a")).isEqualTo(new TileView("A", 2));
        assertThat(DisplayText.tile("microsoft").tone()).as("32비트를 넘는 이름").isEqualTo(expectedTone("microsoft"));
        assertThat(Arrays.stream(new String[] {"a", "b", "c", "d"})
                        .map(o -> DisplayText.tile(o).tone()))
                .containsExactlyInAnyOrder(1, 2, 3, 4);
    }
}
