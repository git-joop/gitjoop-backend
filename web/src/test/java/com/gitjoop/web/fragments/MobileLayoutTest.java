package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-001 수용 기준: 폭 360px에서 가로 스크롤이 생기지 않는다.
 *
 * <p>브라우저 없이 확인할 수 있는 규칙을 공개 페이지가 부르는 CSS(06 §6-2)에 검사한다: 모바일 먼저(넓은 화면은 min-width 미디어 쿼리),
 * 미디어 쿼리 밖에 360px을 넘는 고정 폭이 없음, border-box, 긴 낱말 줄바꿈, 이미지·입력칸 폭 제한.
 * 실제 브라우저 확인 방법은 PR 본문에 적는다.
 */
@WebSliceTest
class MobileLayoutTest {

    static final double MOBILE_PX = 360;
    static final double REM_PX = 16;

    @Autowired
    MockMvc mvc;

    /** 공개 페이지가 부르는 CSS(주석 뺌). */
    String css() throws Exception {
        return RenderedCss.withoutComments(RenderedCss.publicPage(mvc));
    }

    /** 미디어 쿼리 블록을 뺀 CSS (모바일 기본 스타일). */
    String baseCss() throws Exception {
        return RenderedCss.withoutMedia(css());
    }

    @Test
    void 넓은_화면은_min_width_미디어_쿼리로만_넓힌다() throws Exception {
        Matcher m = Pattern.compile("@media\\s*([^{]+)\\{").matcher(css());
        while (m.find()) {
            assertThat(m.group(1)).doesNotContain("max-width");
        }
    }

    @Test
    void 모바일_기본_스타일에_360px을_넘는_고정_폭이_없다() throws Exception {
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
    void 줄바꿈과_상자_크기_규칙이_있다() throws Exception {
        String css = baseCss();
        String all = css();
        assertThat(css).containsPattern("(?s)\\*,\\s*\\*::before,\\s*\\*::after\\s*\\{\\s*box-sizing:\\s*border-box;");
        assertThat(AccentChangeTest.rule(all, "body"))
                .contains("word-break: keep-all;")
                .contains("overflow-wrap: break-word;");
        assertThat(css).containsPattern("(?s)img,\\s*svg,\\s*video\\s*\\{[^}]*max-width:\\s*100%;");
        assertThat(AccentChangeTest.rule(all, ".field__input"))
                .contains("width: 100%;")
                .contains("min-width: 0;");
        assertThat(AccentChangeTest.rule(all, ".wrap"))
                .contains("box-sizing: content-box;")
                .contains("max-width: var(--reading-width);")
                .contains("padding-inline: var(--gutter);");
        // 여러 요소가 한 줄에 놓이는 곳은 줄바꿈을 허용한다. 머리는 360px에서도 한 줄이다(DESIGN §5.3 "머리").
        for (String selector : List.of(".site-footer__links", ".day-row__head")) {
            assertThat(AccentChangeTest.rule(all, selector)).as(selector).contains("flex-wrap: wrap;");
        }
        assertThat(AccentChangeTest.rule(all, ".site-header__inner")).contains("flex-wrap: nowrap;");
    }
}
