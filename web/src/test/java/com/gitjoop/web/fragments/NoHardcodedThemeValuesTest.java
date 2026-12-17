package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-001 수용 기준: site.css와 템플릿에 색 코드·글꼴 이름이 없다(theme.yml에만 있음).
 * 색은 var(--토큰), 글꼴은 var(--font-display)·var(--font-web)·var(--font-mono)로만 쓴다. "site.css"는 공개 페이지가 부르는 CSS 전부다(06 §6-2).
 */
@WebSliceTest
class NoHardcodedThemeValuesTest {

    @Autowired
    MockMvc mvc;

    /** 공개 페이지가 부르는 CSS 전부(주석 포함). */
    String siteCss() throws Exception {
        return RenderedCss.publicPage(mvc);
    }

    String siteCssWithoutComments() throws Exception {
        return RenderedCss.withoutComments(siteCss());
    }

    /** #fff, #a34a06, #a34a06cc 같은 색 코드. */
    static final Pattern HEX_COLOR = Pattern.compile("#[0-9a-fA-F]{3,8}(?![0-9a-zA-Z_-])");
    /** rgb()/hsl() 등 색 함수. */
    static final Pattern COLOR_FUNCTION =
            Pattern.compile("\\b(rgba?|hsla?|hwb|lab|lch|oklab|oklch|color)\\(", Pattern.CASE_INSENSITIVE);
    /** CSS 선언 "속성: 값". */
    static final Pattern DECLARATION = Pattern.compile("([a-zA-Z-]+)\\s*:\\s*([^;{}]+)");
    /** 색을 받는 속성. */
    static final Pattern COLOR_PROPERTY =
            Pattern.compile("color|background(-color)?|border(-(top|right|bottom|left))?(-color)?|outline(-color)?"
                    + "|text-decoration(-color)?|fill|stroke|caret-color|accent-color|box-shadow|text-shadow");
    /** 색 속성 값에 허용하는 낱말 (var(), 크기, 선 모양 등). 이 밖의 낱말은 색 이름으로 본다. */
    static final Set<String> ALLOWED_WORDS = Set.of(
            "var",
            "transparent",
            "currentcolor",
            "inherit",
            "initial",
            "unset",
            "none",
            "solid",
            "dashed",
            "dotted",
            "double",
            "px",
            "rem",
            "em",
            "underline",
            "auto");

    static ThemeView theme() {
        return ThemeLoader.load(new ClassPathResource("theme/theme.yml"));
    }

    /** theme.yml의 글꼴 스택에 나오는 글꼴 이름 전부. */
    static Set<String> fontNames() {
        Set<String> names = new LinkedHashSet<>();
        ThemeView theme = theme();
        for (String stack : List.of(
                theme.fontDisplay(), theme.fontWeb(), theme.fontMono(), theme.fontMail(), theme.fontMailMono())) {
            Arrays.stream(stack.split(","))
                    .map(s -> s.trim().replace("'", "").replace("\"", ""))
                    .filter(s -> !s.isEmpty())
                    .forEach(names::add);
        }
        return names;
    }

    static Stream<Path> templates() {
        return WebAssets.templates().stream();
    }

    @Test
    void site_css에_색_코드가_없다() throws Exception {
        String css = siteCssWithoutComments();
        assertThat(HEX_COLOR.matcher(css).results().map(MatchResult::group).toList())
                .isEmpty();
        assertThat(COLOR_FUNCTION.matcher(css).results().map(MatchResult::group).toList())
                .isEmpty();
    }

    @Test
    void site_css의_색_속성은_var_토큰만_쓴다() throws Exception {
        List<String> violations = new ArrayList<>();
        Matcher m = DECLARATION.matcher(siteCssWithoutComments());
        while (m.find()) {
            String property = m.group(1).toLowerCase(Locale.ROOT);
            String value = m.group(2).trim();
            if (!COLOR_PROPERTY.matcher(property).matches()) {
                continue;
            }
            String withoutVars = value.replaceAll("var\\(--[a-z0-9-]+\\)", " ");
            for (String word : withoutVars.toLowerCase(Locale.ROOT).split("[^a-z]+", -1)) {
                if (!word.isEmpty() && !ALLOWED_WORDS.contains(word)) {
                    violations.add(property + ": " + value);
                }
            }
        }
        assertThat(violations).isEmpty();
    }

    @Test
    void site_css의_글꼴은_var_font_변수만_쓴다() throws Exception {
        String css = siteCssWithoutComments();
        Matcher m = DECLARATION.matcher(css);
        while (m.find()) {
            String property = m.group(1).toLowerCase(Locale.ROOT);
            String value = m.group(2).trim();
            if (property.equals("font-family")) {
                assertThat(value)
                        .as(property)
                        .isIn("var(--font-display)", "var(--font-web)", "var(--font-mono)", "inherit");
            }
            if (property.equals("font")) {
                assertThat(value).as(property).isEqualTo("inherit");
            }
        }
    }

    @Test
    void site_css에_theme_yml의_글꼴_이름이_없다() throws Exception {
        String css = siteCss().toLowerCase(Locale.ROOT);
        assertThat(fontNames())
                .isNotEmpty()
                .allSatisfy(name -> assertThat(css).doesNotContain(name.toLowerCase(Locale.ROOT)));
    }

    @Test
    void FE_008_monospace_box_shadow를_쓰지_않고_gradient는_var_grid_규칙에만_쓴다() throws Exception {
        String css = siteCssWithoutComments();
        assertThat(css).doesNotContainIgnoringCase("monospace").doesNotContain("box-shadow");
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)}").matcher(RenderedCss.withoutMedia(css));
        while (rule.find()) {
            if (rule.group(2).contains("gradient")) {
                assertThat(rule.group(2)).as(rule.group(1).trim()).contains("var(--grid)");
            }
        }
    }

    @Test
    void FE_008_모서리는_radius_변수와_50퍼센트만_미디어_쿼리는_min_width_40em과_60em과_어두운_화면뿐이다() throws Exception {
        String css = siteCssWithoutComments();
        Matcher radius = Pattern.compile("border-radius\\s*:\\s*([^;}]+)").matcher(css);
        List<String> values = new ArrayList<>();
        while (radius.find()) {
            values.add(radius.group(1).trim());
        }
        assertThat(values)
                .isNotEmpty()
                .allSatisfy(
                        v -> assertThat(v)
                                .matches(
                                        "var\\(--radius-(sm|md|lg|pill|mark|head-button|inner|card|panel|seat)\\)|50%|50% 50% 0 0 / 100% 100% 0 0"));
        assertThat(Pattern.compile("@media\\s*([^{]+)\\{")
                        .matcher(css)
                        .results()
                        .map(r -> r.group(1).trim())
                        .distinct()
                        .toList())
                .contains("(min-width: 40em)", "(prefers-color-scheme: dark)")
                .isSubsetOf("(min-width: 40em)", "(min-width: 60em)", "(prefers-color-scheme: dark)");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("templates")
    void 템플릿에_색_코드와_글꼴_이름이_없다(Path template) {
        String html = WebAssets.templateWithoutComments(template);
        assertThat(HEX_COLOR.matcher(html).results().map(MatchResult::group).toList())
                .isEmpty();
        assertThat(COLOR_FUNCTION
                        .matcher(html)
                        .results()
                        .map(MatchResult::group)
                        .toList())
                .isEmpty();
        String lower = html.toLowerCase(Locale.ROOT);
        assertThat(fontNames()).allSatisfy(name -> assertThat(lower).doesNotContain(name.toLowerCase(Locale.ROOT)));
    }

    @Test
    void site_css가_쓰는_토큰은_theme_yml의_라이트_다크에_모두_있다() throws Exception {
        ThemeView theme = theme();
        Matcher m = Pattern.compile("var\\(--([a-z0-9-]+)\\)").matcher(siteCssWithoutComments());
        Set<String> used = new LinkedHashSet<>();
        while (m.find()) {
            used.add(m.group(1));
        }
        used.removeAll(List.of("font-display", "font-web", "font-mono")); // head가 theme 글꼴 값으로 만든다
        used.removeAll(RenderedCss.rootVariables(siteCssWithoutComments()).keySet().stream()
                .map(name -> name.substring(2))
                .toList()); // base.css :root의 모서리·간격·폭 변수
        assertThat(used).contains("accent", "bg", "text");
        assertThat(theme.light().keySet()).containsAll(used);
        assertThat(theme.dark().keySet()).containsAll(used);
    }

    @Test
    void 라이트와_다크의_토큰_이름이_같다() {
        ThemeView theme = theme();
        assertThat(theme.dark().keySet()).isEqualTo(theme.light().keySet());
        // 04-ui-design.md §6 토큰
        assertThat(theme.light())
                .containsKeys(
                        "bg",
                        "surface",
                        "text",
                        "text-muted",
                        "border",
                        "divider",
                        "accent",
                        "up",
                        "down",
                        "on-accent",
                        "error",
                        "preview-text",
                        "preview-bg");
        // FE-005: 유형 배지 토큰은 지웠다
        assertThat(theme.light().keySet()).noneMatch(k -> k.startsWith("badge-"));
    }
}
