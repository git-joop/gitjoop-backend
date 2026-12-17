package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-037 수용 기준: 땅굴 장면·땅 띠·아이콘 조각과 base.css 변수 (DEC-44, DESIGN.md §4·§11.3). */
@WebSliceTest
class BurrowFragmentsTest {

    @Autowired
    MockMvc mvc;

    Document probe() throws Exception {
        return Jsoup.parse(mvc.perform(get(FragmentProbeController.BURROW_PATH))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"burrow, 1280x400, 360x300", "strip, 1280x96, 360x66"})
    void 장면은_어두운_넓은_어두운_넓은_기본_차례로_고르고_꾸밈이다(String name, String desktop, String mobile) throws Exception {
        Element scene = probe().selectFirst(".scene--" + name);
        assertThat(scene).isNotNull();
        assertThat(scene.attr("aria-hidden")).isEqualTo("true");
        assertThat(scene.select("picture > source").stream()
                        .map(s -> s.attr("media") + " " + s.attr("srcset") + " " + size(s))
                        .toList())
                .containsExactly(
                        "(prefers-color-scheme: dark) and (min-width: 40em) " + svg(name, "desktop-dark") + " "
                                + desktop,
                        "(prefers-color-scheme: dark) " + svg(name, "mobile-dark") + " " + mobile,
                        "(min-width: 40em) " + svg(name, "desktop") + " " + desktop);
        Element img = scene.selectFirst("picture > img:last-child");
        assertThat(img).isNotNull();
        assertThat(img.attr("src") + " " + size(img)).isEqualTo(svg(name, "mobile") + " " + mobile);
        assertThat(img.hasAttr("alt")).isTrue();
        assertThat(img.attr("alt")).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"star", "chevron"})
    void 아이콘은_글자색을_따르는_16px_선_그림이고_꾸밈이다(String name) throws Exception {
        Element icon = probe().selectFirst("svg.icon--" + name);
        assertThat(icon).isNotNull();
        assertThat(icon.attr("aria-hidden")).isEqualTo("true");
        assertThat(size(icon)).isEqualTo("16x16");
        assertThat(icon.attr("fill")).isEqualTo("none");
        assertThat(icon.attr("stroke")).isEqualTo("currentColor");
    }

    @Test
    void 빈_별은_장면의_별과_같은_path다() throws Exception {
        Element path = probe().selectFirst("svg.icon--star > path");
        assertThat(path).isNotNull();
        assertThat(Files.readString(BrandAssetsTest.BRAND.resolve("svg/scene-burrow-desktop.svg")))
                .contains("d=\"" + path.attr("d") + "\"");
    }

    @Test
    void base_css에_땅굴_모서리와_선_변수가_있다() throws Exception {
        assertThat(RenderedCss.rootVariables(RenderedCss.publicPage(mvc)))
                .containsEntry("--radius-head-button", "10px")
                .containsEntry("--radius-inner", "14px")
                .containsEntry("--radius-card", "16px")
                .containsEntry("--radius-panel", "20px")
                .containsEntry("--radius-seat", "26%")
                .containsEntry("--radius-seat-wide", "36px")
                .containsEntry("--border-field", "1.5px")
                .containsEntry("--border-flow", "5px")
                .containsEntry("--border-tunnel", "7px");
    }

    private static String svg(String name, String variant) {
        return "/brand/svg/scene-" + name + "-" + variant + ".svg";
    }

    private static String size(Element e) {
        return e.attr("width") + "x" + e.attr("height");
    }
}
