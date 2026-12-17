package com.gitjoop.acceptance.design;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

/**
 * TE-014 기준 5 공용: {@code theme.yml}의 라이트 색 하나만 바꾼 파일을 만들고, 웹·메일에서 그 토큰을 쓰는 자리를 본다
 * (03-frontend-stack.md §3 수용 기준, DESIGN.md §2.1·§8).
 *
 * <p>토큰끼리 값이 같을 수 있으므로(라이트 {@code link} = {@code star-text}) "원래 값이 없다"는 그 토큰을 쓰는 자리에서만 본다(gitjoop-docs#147).
 */
final class ThemeChangeAssertions {

    private ThemeChangeAssertions() {}

    /** 실제 theme.yml에서 {@code colors.light.<token>}만 {@code value}로 바꾼 임시 파일. */
    static Path changedThemeFile(String token, String value) {
        return changedThemeFile(Map.of(token, value));
    }

    /** 실제 theme.yml에서 {@code colors.light}의 주어진 토큰들만 바꾼 임시 파일. */
    static Path changedThemeFile(Map<String, String> values) {
        String original = DesignAcceptanceSupport.realThemeYaml();
        String changed = original;
        for (Map.Entry<String, String> e : values.entrySet()) {
            assertThat(original).as("바꿀 값은 실제 테마에 없는 값").doesNotContainIgnoringCase(e.getValue());
            changed = DesignAcceptanceSupport.withLightColor(changed, e.getKey(), e.getValue());
        }
        try {
            Path file = Files.createTempFile("gitjoop-theme-", ".yml");
            file.toFile().deleteOnExit();
            Files.writeString(file, changed, StandardCharsets.UTF_8);
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 실제 theme.yml의 {@code colors.light.<token>} 값. */
    static String originalLight(String token) {
        String value = DesignAcceptanceSupport.themeColors(DesignAcceptanceSupport.realThemeYaml(), "light")
                .get(token);
        assertThat(value).as("theme.yml colors.light.%s", token).isNotNull();
        return value;
    }

    /**
     * 메일의 버튼: DESIGN.md §8 "버튼" 모양대로 부모 {@code <td>}의 {@code bgcolor}가 {@code accent}이고 {@code <a>}의
     * {@code style}에 {@code display:inline-block}이 있는 {@code <a>}.
     */
    static Elements buttons(String html, String accent) {
        Elements buttons = new Elements();
        for (Element a : Jsoup.parse(html).select("a")) {
            if (isButton(a, accent)) {
                buttons.add(a);
            }
        }
        return buttons;
    }

    /** 메일의 글자 링크: {@link #buttons}가 아닌 {@code <a>} 전부. */
    static Elements textLinks(String html, String accent) {
        Elements links = new Elements();
        for (Element a : Jsoup.parse(html).select("a")) {
            if (!isButton(a, accent)) {
                links.add(a);
            }
        }
        assertThat(links).as("글자 링크").isNotEmpty();
        return links;
    }

    private static boolean isButton(Element a, String accent) {
        Element cell = a.parent();
        return cell != null
                && cell.tagName().equals("td")
                && cell.attr("bgcolor").equalsIgnoreCase(accent)
                && a.attr("style").replace(" ", "").toLowerCase(Locale.ROOT).contains("display:inline-block");
    }

    /** 인증 메일의 "구독 확인하러 가기" 버튼 칸. */
    static Element verifyButtonCell(String html) {
        Element button = Jsoup.parse(html).selectFirst("a:matchesOwn(^구독 확인하러 가기$)");
        assertThat(button).as("인증 메일 버튼").isNotNull();
        Element cell = button.parent();
        assertThat(cell).isNotNull();
        assertThat(cell.tagName()).isEqualTo("td");
        return cell;
    }

    /** 정기 메일의 1위 순위 칩. */
    static Element leadChip(String html) {
        Document doc = Jsoup.parse(html);
        Element chip = doc.selectFirst("span:matchesOwn(^1위$)");
        assertThat(chip).as("1위 칩").isNotNull();
        return chip;
    }

    /** CSS에서 줄 맨 앞의 {@code selector} 규칙 본문. */
    static String cssRule(String css, String selector) {
        Matcher m = Pattern.compile("(?m)^" + Pattern.quote(selector) + " \\{").matcher(css);
        assertThat(m.find()).as(selector + " 규칙").isTrue();
        return css.substring(m.start(), css.indexOf('}', m.start()));
    }
}
