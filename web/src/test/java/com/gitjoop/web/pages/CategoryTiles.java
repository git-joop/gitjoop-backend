package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import org.jsoup.nodes.Element;

/** FE-061 (DEC-60, DESIGN.md §11.3): 그린 분류 타일 한 칸이 그 분류의 클래스와 아이콘이고, 꾸밈이며, 글자와 바깥 주소가 없다. */
final class CategoryTiles {

    /**
     * 분류 코드 → {@code @primer/octicons@19.44.0}의 {@code icons/*-24.svg}에 있는 {@code path}의 {@code d}를 순서대로 줄바꿈으로 이은 글자의
     * SHA-256.
     */
    static final Map<String, String> ICON_PATHS = Map.of(
            "ai-llm", "02989e99dc934cf36e9e9dede4b0dde39144d8e1b33397f77528b4f281d7a4fb",
            "docs", "fcf0f6b381079133628fb4bac396c93bca11b4e2a274c8b8ceee6ea8c1bf7e10",
            "media", "b61c487252985881832e98aa4c57073f367cecc1c8a435f811581f47dd906c4c",
            "dev-tools", "4f13936784748316eef69577fc57730c605111d1fbbf99e8361463d92a1b491c",
            "automation", "114de0db461ea8d49f6d0f82a0057f79088b28aeded3cb818f45dbcdd14a556b",
            "security", "ead1e0b9898f3705ea78879b20df6ffa44ff920cf3e38c65533822351f1a16de",
            "collab", "764281ccc29d580be0ee1ec639f4d6370e2af58d14af26fdfd3ba928b5c0af75",
            "other", "83d03dd45f713509563dbbcd8a9c7b29662a4d115e207080ab7fee397b3ebd9e");

    private CategoryTiles() {}

    static void assertTile(Element tile, String category) {
        assertThat(tile).as("%s 타일", category).isNotNull();
        assertThat(tile.classNames()).containsExactly("tile", "tile--" + category);
        assertThat(tile.attr("aria-hidden")).isEqualTo("true");
        assertThat(tile.text()).as("%s 타일의 글자", category).isEmpty();
        assertThat(tile.children()).hasSize(1);
        Element icon = tile.child(0);
        assertThat(icon.tagName()).isEqualTo("svg");
        assertThat(icon.classNames()).containsExactly("tile__icon");
        assertThat(icon.attr("aria-hidden")).isEqualTo("true");
        assertThat(icon.attr("viewBox")).isEqualTo("0 0 24 24");
        assertThat(icon.attr("fill")).isEqualTo("currentColor");
        assertThat(icon.children())
                .as("요청을 만드는 요소 없이 path만")
                .allMatch(e -> e.normalName().equals("path"));
        assertThat(sha256(String.join("\n", icon.select("path").eachAttr("d"))))
                .as("%s 아이콘의 path", category)
                .isEqualTo(ICON_PATHS.get(category));
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
