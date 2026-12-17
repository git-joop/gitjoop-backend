package com.gitjoop.acceptance.welcome;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.view.ThemeView;
import com.gitjoop.mail.send.OutgoingMail;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-015 ⑨ 모양 (F-043, DEC-33): 환영 메일이 메일 적용 방식(DESIGN.md §8)과 메일 이미지 규칙(§8.1)을 지킨다.
 * 색 기대값은 앱이 실제 {@code theme/theme.yml}에서 읽은 {@code ThemeView}의 light 값이다(파일 줄 순서에 기대지 않는다).
 */
@DisplayName("F-043 환영 메일 모양")
class WelcomeMailShapeAcceptanceTest extends WelcomeAcceptanceSupport {

    private static final LocalDate LATEST = LocalDate.of(2026, 11, 24);
    private static final String PNG_PREFIX = BASE + "/brand/png/";
    private static final Set<Integer> SHORT_RANKS = Set.of(2, 5, 10);

    @Autowired
    ThemeView theme;

    /** DESIGN.md §8 "없음" 목록: 메일 앱이 지우거나 무시하는 것과 §8.1에서 쓰지 않는 것. */
    private static final String[] ABSENT = {
        "<style",
        "<link",
        "<script",
        "@media",
        "<svg",
        ".svg",
        "var(--",
        "@font-face",
        "srcset",
        "background-image",
        "<map",
        "usemap",
        "data:",
        "cid:",
        "rgba("
    };

    @Test
    @DisplayName("TE-015 ⑨모양(F-043): 글자 링크 색이 theme.light.link이고 DESIGN.md §8 \"없음\" 목록이 없다")
    void linkColorAndAbsentList() throws Exception {
        OutgoingMail mail = welcomeMail();
        String link = theme.light().get("link");
        assertThat(link).as("theme.yml의 colors.light.link").matches("#[0-9a-fA-F]{6}");
        Document doc = Jsoup.parse(mail.html());

        Elements links = doc.select("a");
        assertThat(links).as("글자 링크(수신 거부·레포 이름·아카이브)").hasSizeGreaterThanOrEqualTo(10 + 3);
        for (Element a : links) {
            assertThat(a.attr("style")).as("글자 링크 %s", a.text()).contains("color:" + link + ";");
        }
        assertThat(mail.html()).as("DESIGN.md §8 없음 목록").doesNotContain(ABSENT);
        // Gmail은 HTML이 102KB를 넘으면 뒷부분을 잘라 숨긴다 (DESIGN.md §8.1 자동 검사)
        assertThat(mail.html().getBytes(StandardCharsets.UTF_8).length).isLessThan(102 * 1024);
        assertThat(mail.text()).as("텍스트 버전").isNotBlank().doesNotContain("<img", "brand/png");
    }

    @Test
    @DisplayName(
            "TE-015 ⑨모양(DEC-33): 머리에 로고와 웃는 얼굴(alt=\"환영해요\"), 모든 <img>는 {site.baseUrl}/brand/png/…png + 비어 있지 않은 alt + width·height, 표정은 1위 항목에만")
    void imagesFollowMailImageRules() throws Exception {
        publishDay(LATEST, "latest");
        assertImagesFollowRules(subscribeAndReceiveWelcome(READER).mail(), "latest");
    }

    @Test
    @DisplayName("TE-015 ⑨모양(DEC-33): 짧은 소개가 섞인 날에도 모든 <img> 규칙을 지키고 40×40 표정은 1위 항목에만 있다(짧은 소개 항목에도 없음)")
    void imagesFollowMailImageRulesWithShortIntroductions() throws Exception {
        publishMixedDay(LATEST, "mixed", SHORT_RANKS);
        OutgoingMail mail = subscribeAndReceiveWelcome(READER).mail();
        for (int rank = 1; rank <= 10; rank++) {
            String name = repo("mixed", rank);
            assertThat(mail.html())
                    .as("%d위 카드: 짧은 소개는 이름 한 줄, 전체 소개는 이름 ↗", rank)
                    .contains(SHORT_RANKS.contains(rank) ? ">" + name + "</a>" : ">" + name + " ↗</a>");
        }
        assertImagesFollowRules(mail, "mixed");
    }

    private static void assertImagesFollowRules(OutgoingMail mail, String owner) {
        Document doc = Jsoup.parse(mail.html());

        Elements images = doc.select("img");
        assertThat(images).as("머리 2개 + 1위 표정 1개").hasSize(2 + 1);
        for (Element img : images) {
            String src = img.attr("src");
            assertThat(src).as("이미지 주소").startsWith(PNG_PREFIX).endsWith(".png");
            assertThat(src.substring(PNG_PREFIX.length()))
                    .as("brand/png 바로 아래 파일")
                    .doesNotContain("/");
            assertThat(img.attr("alt")).as("%s의 alt", src).isNotBlank();
            assertThat(img.attr("width")).as("%s의 width", src).matches("[1-9][0-9]*");
            assertThat(img.attr("height")).as("%s의 height", src).matches("[1-9][0-9]*");
            assertThat(img.closest("a")).as("%s를 링크로 감싸지 않는다", src).isNull();
        }

        Element logo = images.get(0);
        assertThat(logo.attr("src")).isEqualTo(PNG_PREFIX + "logo-horizontal-2x.png");
        assertThat(logo.attr("alt")).as("로고 alt = site.name").isEqualTo("깃줍");
        assertThat(logo.attr("width") + "x" + logo.attr("height")).isEqualTo("105x40");
        Element happy = images.get(1);
        assertThat(happy.attr("src")).isEqualTo(PNG_PREFIX + "mole-09-cheering-160.png");
        assertThat(happy.attr("alt")).isEqualTo("환영해요");
        assertThat(happy.attr("width") + "x" + happy.attr("height")).isEqualTo("80x80");
        Element head = logo.closest("td[bgcolor]");
        assertThat(head).as("머리 칸").isNotNull();
        assertThat(happy.closest("td[bgcolor]")).as("웃는 얼굴은 로고와 같은 머리 칸에 있다").isEqualTo(head);
        assertThat(head.text()).contains("구독을 환영해요");

        for (int rank = 1; rank <= 10; rank++) {
            Element name = doc.selectFirst("a[href=https://github.com/" + repo(owner, rank) + "]");
            assertThat(name).as("%d위 레포 링크", rank).isNotNull();
            Elements faces = name.closest("td").select("img");
            if (rank != 1) {
                assertThat(faces).as("%d위 항목에는 그림이 없다", rank).isEmpty();
                continue;
            }
            assertThat(faces).as("1위 항목의 표정").hasSize(1);
            Element face = faces.getFirst();
            assertThat(face.attr("src")).isEqualTo(PNG_PREFIX + "mole-09-cheering-80.png");
            assertThat(face.attr("alt")).isEqualTo("오늘의 1위");
            assertThat(face.attr("width") + "x" + face.attr("height")).isEqualTo("40x40");
        }
    }

    private OutgoingMail welcomeMail() throws Exception {
        publishDay(LATEST, "latest");
        return subscribeAndReceiveWelcome(READER).mail();
    }
}
