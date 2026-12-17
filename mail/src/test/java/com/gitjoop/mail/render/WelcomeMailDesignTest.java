package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.StayLineView;
import com.gitjoop.core.view.ThemeView;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * FE-010 수용 기준: 환영 메일의 구성·문구(04-ui-design.md §4.4·§8.3)와 디자인(DESIGN.md §8·§8.1). 정기 메일과 같은 판·머리·본문
 * 조각(FE-027: 새로 들어온 레포·계속 있는 레포)·꼬리말을 쓰고, 머리 표정만 웃는 얼굴이며 미리보기 띠는 없다.
 */
class WelcomeMailDesignTest {

    static final String BASE = MailDesignTest.BASE;
    static final String PNG = MailDesignTest.PNG;
    static final String UNSUBSCRIBE_URL = MailDesignTest.UNSUBSCRIBE_URL;
    static final ThemeView ROLES = MailDesignTest.ROLES;
    static final ThemeView REAL = MailDesignTest.REAL;
    static final String THANKS = "구독해 주셔서 고마워요.";
    static final String LIKE_THIS = "매일 아침 8시(KST)에 아래와 같은 메일이 와요.";
    static final String NO_DIGEST_DAILY = "매일 아침 8시(KST)에 GitHub Trending 탑10을 한국어로 보내 드려요.";
    static final String FIRST_MAIL = "첫 메일이 나가면 아침 8시에 보내 드릴게요.";
    static final String PREPARING = "지금은 준비 기간이라, 정기 메일은 정식 발송이 시작되면 보내드려요.";
    static final String PREVIEW_STRIP = "미리보기 메일이에요";

    final MailTemplateRenderer renderer = new MailTemplateRenderer();
    final DigestSamples samples = new DigestSamples(BASE);

    String welcome(String template, DigestView digest, boolean previewMode, ThemeView theme) {
        Map<String, Object> model = new HashMap<>();
        model.put("digest", digest);
        model.put("unsubscribeUrl", UNSUBSCRIBE_URL);
        model.put("previewMode", previewMode);
        model.put("site", MailDesignTest.SITE);
        model.put("theme", theme);
        return renderer.render(template, model);
    }

    String html(DigestView digest, boolean previewMode, ThemeView theme) {
        return welcome("mail/welcome.html", digest, previewMode, theme);
    }

    String text(DigestView digest, boolean previewMode) {
        return welcome("mail/welcome.txt", digest, previewMode, REAL);
    }

    String daily(String template, DigestView digest, ThemeView theme) {
        return renderer.render(
                template,
                Map.of(
                        "digest",
                        digest,
                        "unsubscribeUrl",
                        UNSUBSCRIBE_URL,
                        "site",
                        MailDesignTest.SITE,
                        "theme",
                        theme));
    }

    DigestView digestOrNull(boolean hasDigest) {
        return hasDigest ? samples.digestFull() : null;
    }

    static List<String> expectedSentences(DigestView digest, boolean previewMode) {
        List<String> expected = new ArrayList<>();
        expected.add(THANKS);
        if (digest != null) {
            expected.add(LIKE_THIS);
            expected.add("아래는 " + digest.dateLabel() + " 메일이에요.");
        } else {
            expected.add(NO_DIGEST_DAILY);
            expected.add(FIRST_MAIL);
        }
        if (previewMode) {
            expected.add(PREPARING);
        }
        return expected;
    }

    /** 본문 조각(새로 들어온 레포·빈손 안내·계속 있는 레포)의 표: 구역 제목이 든 {@code <table>}. */
    static Element top10(Document doc) {
        Element title = doc.selectFirst("td:matchesOwn(^(새로 들어온 레포|계속 있는 레포)$)");
        return title == null ? null : title.closest("table");
    }

    static void assertInOrder(String text, String... parts) {
        int from = 0;
        for (String part : parts) {
            int at = text.indexOf(part, from);
            assertThat(at).as("'" + part + "'의 순서").isGreaterThanOrEqualTo(from);
            from = at + part.length();
        }
    }

    @ParameterizedTest(name = "digest {0}, previewMode {1}")
    @CsvSource({"true,false", "true,true", "false,false", "false,true"})
    void 네_경우의_미리보기_문구_안내_문장_구역_순서가_04_4_4와_8_3과_같다(boolean hasDigest, boolean previewMode) {
        DigestView digest = digestOrNull(hasDigest);
        Document doc = Jsoup.parse(html(digest, previewMode, REAL));

        Element preheader = doc.body().child(0);
        assertThat(preheader.attr("style")).startsWith("display:none;");
        assertThat(preheader.text())
                .isEqualTo(
                        hasDigest
                                ? digest.dateLabel() + " 메일을 담았어요. 매일 아침 8시에 이런 메일이 와요."
                                : "매일 아침 8시에 GitHub Trending 탑10을 보내 드려요.");

        Element intro = doc.selectFirst("p:matchesOwn(^" + THANKS + "$)").parent();
        assertThat(intro.select("p").eachText()).containsExactlyElementsOf(expectedSentences(digest, previewMode));

        String body = doc.body().text().substring(preheader.text().length());
        if (hasDigest) {
            assertThat(top10(doc)).isNotNull();
            assertInOrder(
                    body,
                    "구독을 환영해요",
                    "수신 거부",
                    THANKS,
                    "새로 들어온 레포",
                    digest.newRepos().getFirst().rankLabel(),
                    digest.newRepos().getLast().fullName(),
                    "계속 있는 레포",
                    digest.stayRepos().getLast().fullName(),
                    "지난 메일 모아 보기 →",
                    "이 메일은 깃줍을 구독한 분께 보내요.",
                    "수신 거부");
        } else {
            assertThat(top10(doc)).isNull();
            assertThat(doc.select("img[width=40]")).isEmpty();
            assertInOrder(body, "구독을 환영해요", "수신 거부", THANKS, "지난 메일 모아 보기 →", "이 메일은 깃줍을 구독한 분께 보내요.", "수신 거부");
        }
        assertThat(doc.title()).isEqualTo("[깃줍] 구독을 환영해요");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void 머리에_로고와_웃는_얼굴이_있고_졸린_얼굴은_없다(boolean hasDigest) {
        Document doc = Jsoup.parse(html(digestOrNull(hasDigest), false, ROLES));
        Element logo = doc.selectFirst("img[src=" + PNG + "logo-horizontal-2x.png]");
        assertThat(logo).isNotNull();
        assertThat(logo.attr("alt")).isEqualTo("깃줍");
        assertThat(logo.attr("width")).isEqualTo("105");
        assertThat(logo.attr("height")).isEqualTo("40");
        assertThat(logo.attr("style")).isEqualTo(MailDesignTest.imageStyle(105, 40, ROLES));
        Element happy = doc.selectFirst("img[src=" + PNG + "mole-09-cheering-160.png][width=80]");
        assertThat(happy).isNotNull();
        assertThat(happy.attr("alt")).isEqualTo("환영해요");
        assertThat(happy.attr("height")).isEqualTo("80");
        assertThat(happy.attr("style")).isEqualTo(MailDesignTest.imageStyle(80, 80, ROLES));
        Element head = logo.closest("td[bgcolor]");
        assertThat(head.attr("bgcolor")).isEqualTo(ROLES.light().get("surface"));
        assertThat(head.select("img")).containsExactly(logo, happy);
        assertThat(head.select("td:matchesOwn(^구독을 환영해요$)").attr("style"))
                .contains("font-size:22px;", "font-weight:bold;");
        assertThat(doc.select("img")).first().isEqualTo(logo);
        assertThat(doc.html()).doesNotContain("sleepy").doesNotContain("좋은 아침이에요");
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small", "preview", "empty-handed"})
    void 탑10_부분은_같은_digest의_정기_메일_탑10_부분과_같다(String scenario) {
        DigestView digest = samples.digest(scenario);
        Element welcome = top10(Jsoup.parse(html(digest, false, ROLES)));
        Element regular = top10(Jsoup.parse(daily("mail/daily.html", digest, ROLES)));
        assertThat(welcome).isNotNull();
        assertThat(regular).isNotNull();
        assertThat(welcome.outerHtml()).isEqualTo(regular.outerHtml());
        assertThat(welcome.select("img[width=40]"))
                .hasSize(MailDesignTest.faceCount(digest))
                .hasSize(digest.hasNew() ? 1 : 0);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void 미리보기로_만든_날이어도_미리보기_띠가_없다(boolean previewMode) {
        DigestView previewDay = samples.digestPreview();
        assertThat(previewDay.preview()).isTrue();
        assertThat(daily("mail/daily.html", previewDay, REAL)).contains(PREVIEW_STRIP);

        assertThat(html(previewDay, previewMode, REAL)).doesNotContain(PREVIEW_STRIP);
        assertThat(text(previewDay, previewMode)).doesNotContain(PREVIEW_STRIP);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void 수신_거부_링크는_머리말과_꼬리말_두_곳이고_둘_다_unsubscribeUrl이다(boolean hasDigest) {
        Document doc = Jsoup.parse(html(digestOrNull(hasDigest), false, ROLES));
        List<Element> links = doc.select("a:matchesOwn(^수신 거부$)");
        assertThat(links).hasSize(2);
        assertThat(links).allSatisfy(a -> assertThat(a.attr("href")).isEqualTo(UNSUBSCRIBE_URL));
        assertThat(links.getFirst().closest("td[bgcolor]").attr("bgcolor"))
                .isEqualTo(ROLES.light().get("surface"));
        assertThat(links.getLast().closest("td[bgcolor]").text()).contains("지난 메일 모아 보기 →");
        assertThat(doc.select("a[href=" + UNSUBSCRIBE_URL + "]")).hasSize(2);
        assertThat(doc.selectFirst("a:matchesOwn(^지난 메일 모아 보기 →$)").attr("href"))
                .isEqualTo(BASE + "/archive/dates");
    }

    @Test
    void 글자_링크는_모두_link_색이고_accent를_쓰지_않는다() {
        Document doc = Jsoup.parse(html(samples.digestFull(), true, ROLES));
        for (Element a : doc.select("a")) {
            assertThat(a.attr("style"))
                    .as(a.text())
                    .contains("color:" + ROLES.light().get("link") + ";");
        }
        assertThat(doc.html()).doesNotContain(ROLES.light().get("accent"));
        assertThat(doc.text()).doesNotContain("•");
    }

    @Test
    void 메일_앱이_지우는_요소가_없고_그림_규칙_6자리_색_13px_이상_102KB_미만을_지킨다() {
        DigestView full = MailDesignTest.allFull(samples.digestFull());
        assertThat(full.newRepos())
                .hasSize(10)
                .allSatisfy(card -> assertThat(card.kind()).isEqualTo(CardKind.FULL));
        List<String> mails = new ArrayList<>();
        for (DigestView digest : new DigestView[] {full, samples.digestPreview(), null}) {
            for (boolean previewMode : new boolean[] {false, true}) {
                mails.add(html(digest, previewMode, REAL));
            }
        }
        for (String html : mails) {
            assertThat(html).doesNotContainPattern("(?i)<style|<link|<script|<svg|var\\(|@media|box-shadow|gradient");
            MailDesignTest.assertImagesFollowRules(html, BASE);
            Document doc = Jsoup.parse(html);
            for (Element e : doc.getAllElements()) {
                for (String attribute : List.of("style", "bgcolor")) {
                    Matcher hash = MailDesignTest.HASH.matcher(e.attr(attribute));
                    while (hash.find()) {
                        assertThat(hash.group())
                                .as(e.tagName() + " " + attribute)
                                .matches("#[0-9a-f]{6}");
                    }
                }
                String style = e.attr("style");
                if (style.startsWith("display:none;")) {
                    continue;
                }
                Matcher size = MailDesignTest.FONT_SIZE.matcher(style);
                while (size.find()) {
                    assertThat(Integer.parseInt(size.group(1)))
                            .as(e.tagName() + " " + style)
                            .isGreaterThanOrEqualTo(13);
                }
            }
            assertThat(html.getBytes(StandardCharsets.UTF_8).length).isLessThan(102 * 1024);
        }
    }

    @ParameterizedTest(name = "digest {0}, previewMode {1}")
    @CsvSource({"true,false", "true,true", "false,false", "false,true"})
    void 텍스트_버전에_안내_문장_탑10_아카이브_수신_거부_주소가_있다(boolean hasDigest, boolean previewMode) {
        DigestView digest = digestOrNull(hasDigest);
        String text = text(digest, previewMode);

        List<String> order = new ArrayList<>(expectedSentences(digest, previewMode));
        order.addFirst(UNSUBSCRIBE_URL);
        if (hasDigest) {
            order.add("━━ 새로 들어온 레포 ━━");
            for (RepoCardView card : digest.newRepos()) {
                order.add(card.fullName());
            }
            order.add("━━ 계속 있는 레포 ━━");
            for (StayLineView line : digest.stayRepos()) {
                order.add(line.fullName());
            }
        }
        order.add("지난 메일 모아 보기 → " + BASE + "/archive/dates");
        order.add("수신 거부: " + UNSUBSCRIBE_URL);
        assertInOrder(text, order.toArray(String[]::new));
        assertThat(text.split(Pattern.quote(UNSUBSCRIBE_URL), -1)).hasSize(3);
        if (hasDigest) {
            String regular = daily("mail/daily.txt", digest, REAL);
            assertThat(section(text)).isEqualTo(section(regular));
        } else {
            assertThat(text)
                    .doesNotContain("새로 들어온 레포")
                    .doesNotContain("계속 있는 레포")
                    .doesNotContain("★");
        }
        assertThat(text).doesNotContain("<").doesNotContain(PREVIEW_STRIP);
    }

    /** 텍스트 버전의 본문 부분: 첫 구역 제목부터 꼬리말 구분선 앞까지. */
    static String section(String text) {
        int start = text.indexOf("━━ 새로 들어온 레포 ━━");
        int end = text.indexOf("──────────");
        assertThat(start).isNotNegative();
        return text.substring(start, end);
    }
}
