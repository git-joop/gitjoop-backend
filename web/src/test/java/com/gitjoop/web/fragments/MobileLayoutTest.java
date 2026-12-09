package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * FE-001 수용 기준: 폭 360px에서 가로 스크롤이 생기지 않는다.
 *
 * <p>브라우저 없이 확인할 수 있는 규칙을 site.css에 검사한다: 모바일 먼저(넓은 화면은 min-width 미디어 쿼리),
 * 미디어 쿼리 밖에 360px을 넘는 고정 폭이 없음, border-box, 긴 낱말 줄바꿈, 이미지·입력칸 폭 제한.
 * 실제 브라우저 확인 방법은 PR 본문에 적는다.
 */
class MobileLayoutTest {

    static final double MOBILE_PX = 360;
    static final double REM_PX = 16;

    /** 미디어 쿼리 블록을 뺀 site.css (모바일 기본 스타일). */
    static String baseCss() {
        String css = WebAssets.siteCssWithoutComments();
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < css.length()) {
            int media = css.indexOf("@media", i);
            if (media < 0) {
                out.append(css, i, css.length());
                break;
            }
            out.append(css, i, media);
            int depth = 0;
            int j = css.indexOf('{', media);
            for (; j < css.length(); j++) {
                if (css.charAt(j) == '{') depth++;
                if (css.charAt(j) == '}' && --depth == 0) break;
            }
            i = j + 1;
        }
        return out.toString();
    }

    @Test
    void 넓은_화면은_min_width_미디어_쿼리로만_넓힌다() {
        Matcher m = Pattern.compile("@media\\s*([^{]+)\\{").matcher(WebAssets.siteCssWithoutComments());
        while (m.find()) {
            assertThat(m.group(1)).doesNotContain("max-width");
        }
    }

    @Test
    void 모바일_기본_스타일에_360px을_넘는_고정_폭이_없다() {
        Matcher m = Pattern.compile("(?<![a-z-])(width|min-width|flex-basis|grid-template-columns)\\s*:\\s*([^;]+);")
                .matcher(baseCss());
        List<String> tooWide = new ArrayList<>();
        while (m.find()) {
            Matcher len = Pattern.compile("([0-9.]+)(px|rem|em)").matcher(m.group(2));
            while (len.find()) {
                double px = Double.parseDouble(len.group(1)) * (len.group(2).equals("px") ? 1 : REM_PX);
                if (px > MOBILE_PX) {
                    tooWide.add(m.group(0));
                }
            }
        }
        assertThat(tooWide).isEmpty();
    }

    @Test
    void 줄바꿈과_상자_크기_규칙이_있다() {
        String css = baseCss();
        assertThat(css).containsPattern("(?s)\\*,\\s*\\*::before,\\s*\\*::after\\s*\\{\\s*box-sizing:\\s*border-box;");
        assertThat(AccentChangeTest.rule("body")).contains("overflow-wrap: anywhere;");
        assertThat(css).containsPattern("(?s)img,\\s*svg,\\s*video\\s*\\{[^}]*max-width:\\s*100%;");
        assertThat(AccentChangeTest.rule(".field__input"))
                .contains("width: 100%;")
                .contains("min-width: 0;");
        assertThat(AccentChangeTest.rule(".container")).contains("width: 100%;").contains("max-width:");
        // 여러 요소가 한 줄에 놓이는 곳은 줄바꿈을 허용한다
        for (String selector : List.of(".site-header__inner", ".site-footer__links", ".row")) {
            assertThat(AccentChangeTest.rule(selector)).as(selector).contains("flex-wrap: wrap;");
        }
    }
}
