package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.web.WebSliceTest;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-008 수용 기준: W4·W12·500·W8 빈 목록·레포가 0개인 날에 표정(88px, 판 안, alt="")이 제목 위에 있고, W9·W10의
 * 순위 목록에는 표정 그림이 없다. 화면의 모든 img src는 앱 안 주소(/로 시작)다 (DESIGN.md §5.3·§5.5, 04 §7.4·§7.5). FE-029: 화면마다
 * 정해진 자리(W4 응원, W12 갸우뚱, 500 울음, W8·W9 빈 날 졸림, DESIGN.md §5.2 ②).
 */
@WebSliceTest
class MoleFacePagesTest {

    static final String CHEERING = "/brand/svg/mole-09-cheering.svg";
    static final String CONFUSED = "/brand/svg/mole-11-confused.svg";
    static final String CRYING = "/brand/svg/mole-10-crying.svg";
    static final String SLEEPY = "/brand/svg/mole-04-sleepy.svg";

    @Autowired
    MockMvc mvc;

    Document render(String path) throws Exception {
        return Jsoup.parse(mvc.perform(get(path))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
    }

    static String subscribePage(String template) {
        return SubscribePageProbeController.PATH + template + "?scenario=default";
    }

    static String archivePage(String page, String scenario) {
        return ArchivePageProbeController.PATH + page + "?scenario=" + scenario;
    }

    static Stream<Arguments> 얼굴이_있는_화면() {
        return Stream.of(
                Arguments.of("W4", subscribePage("pages/verify-done"), CHEERING, "h1"),
                Arguments.of("W12", subscribePage("error/404"), CONFUSED, "h1"),
                Arguments.of("500", subscribePage("error/500"), CRYING, "h1"),
                Arguments.of("W8 빈 목록", archivePage("archive-list", "empty"), SLEEPY, "p"),
                Arguments.of("W9 레포 0개", archivePage("archive-detail", "no-rows"), SLEEPY, "p"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("얼굴이_있는_화면")
    void 표정_그림이_판_안에_꾸밈_그림으로_글_위에_있다(String name, String path, String src, String next) throws Exception {
        Elements faces = render(path).select("main img[src^=/brand/svg/mole-]");
        assertThat(faces).as(name).hasSize(1);
        Element img = faces.first();
        assertThat(img.attr("src")).isEqualTo(src);
        assertThat(img.hasAttr("alt")).isTrue();
        assertThat(img.attr("alt")).isEmpty();
        assertThat(img.attr("width")).isEqualTo("88");
        assertThat(img.attr("height")).isEqualTo("88");
        Element disc = img.parent();
        assertThat(disc).isNotNull();
        assertThat(disc.hasClass("mascot")).isTrue();
        Element after = disc.nextElementSibling();
        assertThat(after).as(name + " 그림 뒤").isNotNull();
        assertThat(after.tagName()).isEqualTo(next);
    }

    static Stream<Arguments> 표정이_없는_화면() {
        return Stream.of(
                Arguments.of(archivePage("archive-detail", "full")),
                Arguments.of(archivePage("archive-detail", "small")),
                Arguments.of(archivePage("repo", "repo-no-image")),
                Arguments.of(archivePage("repo", "repo-short-only")),
                Arguments.of(archivePage("archive-list", "list")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("표정이_없는_화면")
    void W9_W10_W8_목록에는_표정_그림이_없다(String path) throws Exception {
        String w10 = archivePage("repo", "");
        if (!path.startsWith(w10)) {
            assertThat(render(path).select("main img")).isEmpty();
            return;
        }
        var log = new RepoPageSamples("https://gitjoop.test")
                .repoPage(path.substring(w10.length()))
                .log();
        Elements faces = render(path).select("main img:not(.repo-image)");
        assertThat(faces).hasSize(log.size());
        for (int i = 0; i < faces.size(); i++) {
            Element img = faces.get(i);
            assertThat(img.attr("src"))
                    .isEqualTo("/brand/svg/" + log.get(i).face().file() + ".svg");
            assertThat(img.attr("alt")).isEqualTo(log.get(i).face().alt());
            assertThat(img.attr("width")).isEqualTo("44");
            assertThat(img.attr("height")).isEqualTo("44");
            assertThat(img.parent().hasClass("mascot--small")).isTrue();
            assertThat(img.parent().parent().hasClass("intro-log__row")).isTrue();
        }
    }

    static Stream<Arguments> 모든_화면() {
        return Stream.concat(
                Stream.concat(얼굴이_있는_화면().map(a -> Arguments.of(a.get()[1])), 표정이_없는_화면()),
                Stream.of(
                        Arguments.of(SubscribePageProbeController.PATH + "pages/subscribe?scenario=no-errors"),
                        Arguments.of(archivePage("home", "latest"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("모든_화면")
    void 모든_img와_source는_앱_안_주소이고_머리에_로고_그림이_있다(String path) throws Exception {
        Document page = render(path);
        assertThat(page.select("img"))
                .isNotEmpty()
                .allSatisfy(img -> assertThat(img.attr("src")).matches("/[^/].*"));
        assertThat(page.select("source"))
                .allSatisfy(s -> assertThat(s.attr("srcset")).matches("/[^/].*"));
        Elements logo = page.select("header.site-header a.logo img");
        assertThat(logo).hasSize(1);
        assertThat(logo.attr("src")).isEqualTo("/brand/svg/logo-horizontal.svg");
        assertThat(logo.attr("alt")).isEqualTo("깃줍");
    }
}
