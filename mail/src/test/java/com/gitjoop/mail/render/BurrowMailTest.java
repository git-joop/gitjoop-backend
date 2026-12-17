package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.ThemeView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FE-039 수용 기준 (DEC-44, DESIGN.md §8·§8.1·§11.6): 정기·환영·인증 메일이 같은 땅굴 모양이다. */
class BurrowMailTest {

    private static final ThemeView ROLES = MailDesignTest.ROLES;
    private static final List<String> OLD_TOKENS =
            List.of("bg", "paper", "surface", "border", "divider", "text", "text-muted", "star-text", "link");

    /** DESIGN.md §11.6·§2.2의 글자/바탕 쌍 가운데 메일이 쓰는 것. {@code card}/{@code ink}는 순위 표시({@code page}/{@code ink}와 같은 값). */
    private static final Set<String> PAIRS = Set.of(
            "ink/card",
            "ink/story",
            "ink/sky-read",
            "text-soft/card",
            "text-soft/story",
            "text-soft/sky-read",
            "ink-link/card",
            "ink-link/story",
            "card/ink",
            "up/card",
            "down/card",
            "on-star/star",
            "on-tag/tag",
            "on-accent/accent",
            "preview-text/preview-bg");

    private static final Pattern COLOR = Pattern.compile("(?<![\\w-])color:(#[0-9a-f]{6});");
    private static final Pattern BACKGROUND = Pattern.compile("background-color:(#[0-9a-f]{6});");

    private final MailTemplateRenderer renderer = new MailTemplateRenderer();
    private final DigestSamples samples = new DigestSamples(MailDesignTest.BASE);

    private String render(String mail, @Nullable DigestView digest) {
        Map<String, Object> model = new HashMap<>();
        model.put("digest", digest);
        model.put("previewMode", true);
        model.put("unsubscribeUrl", MailDesignTest.UNSUBSCRIBE_URL);
        model.put("verifyUrl", MailDesignTest.VERIFY_URL);
        model.put("site", MailDesignTest.SITE);
        model.put("theme", ROLES);
        if (mail.equals("verify")) {
            model.keySet().removeAll(Set.of("digest", "previewMode", "unsubscribeUrl"));
        }
        return renderer.render("mail/" + mail + ".html", model);
    }

    /** 순위 변화 ▲·▼·–가 모두 있는 날, 짧은 소개가 많은 날, 미리보기 날, 0개인 날, 담을 메일이 없는 환영 메일, 인증 메일. */
    private Map<String, String> allMails() {
        Map<String, String> mails = new LinkedHashMap<>();
        List<DigestView> digests = new ArrayList<>();
        digests.add(MailTemplatesTest.withChanges(
                samples.digestFull(), Map.of(3, RankTrend.DOWN, 5, RankTrend.SAME, 8, RankTrend.UP)));
        for (String scenario : List.of("small", "preview", "empty-handed")) {
            digests.add(samples.digest(scenario));
        }
        for (int i = 0; i < digests.size(); i++) {
            mails.put("daily " + i, render("daily", digests.get(i)));
            mails.put("welcome " + i, render("welcome", digests.get(i)));
        }
        mails.put("welcome null", render("welcome", null));
        mails.put("verify", render("verify", null));
        return mails;
    }

    private static String c(String token) {
        return MailDesignTest.c(token);
    }

    @ParameterizedTest
    @CsvSource({
        "daily, scene-mail-sleepy, 좋은 아침이에요, 오늘 주운 레포 4개, 1",
        "welcome, scene-mail-cheering, 환영해요, 구독을 환영해요, 1",
        "verify, scene-mail-basic, 반가워요, 구독 인증을 완료해 주세요, 0"
    })
    void 세_메일은_하늘_머리_땅굴_그림_흰_본문_꼬리말_칸_순서다(String mail, String file, String alt, String title, int unsubscribe) {
        Document doc = Jsoup.parse(render(mail, samples.digestFull()));
        assertThat(doc.body().attr("style")).contains("background-color:" + c("mail-page") + ";");
        Element main = doc.selectFirst("table[width=640]");
        assertThat(main).isNotNull();
        assertThat(main.attr("style")).contains("width:100%;max-width:640px;");
        assertThat(main.parent().closest("table").attr("bgcolor")).isEqualTo(c("mail-page"));

        Element frame = main.selectFirst("table[bgcolor=" + c("card") + "]");
        assertThat(frame).isNotNull();
        assertThat(frame.attr("style")).contains("border-radius:16px;").doesNotContain("border:");
        List<Element> cells =
                frame.child(0).children().stream().map(row -> row.child(0)).toList();
        assertThat(cells).hasSizeGreaterThanOrEqualTo(4);
        Element head = cells.get(0);
        assertThat(head.attr("bgcolor")).isEqualTo(c("sky-read"));
        assertThat(head.attr("style")).contains("padding:16px 6% 24px 6%;", "border-radius:16px 16px 0 0;");
        assertThat(head.select("p").last().text()).isEqualTo(title);
        assertThat(head.select("p").last().attr("style")).contains("font-size:30px;", "color:" + c("ink") + ";");
        assertThat(head.select("a:matchesOwn(^수신 거부$)")).hasSize(unsubscribe);
        if (mail.equals("daily")) {
            assertThat(head.select("p").first().text()).isEqualTo("11월 25일 (수)");
        } else {
            assertThat(head.select("p")).hasSize(1);
        }

        Element scene = MailDesignTest.scene(doc, file, alt, ROLES);
        assertThat(scene.parent()).isEqualTo(cells.get(1));
        assertThat(cells.get(1).attr("style")).startsWith("padding:0;");
        for (Element body : cells.subList(2, cells.size() - 1)) {
            assertThat(body.attr("bgcolor")).isEqualTo(c("card"));
            assertThat(body.attr("style")).containsPattern("padding:(32px|0) 6%");
        }
        Element footer = cells.getLast();
        assertThat(footer.attr("bgcolor")).isEqualTo(c("story"));
        assertThat(footer.attr("style"))
                .contains("padding:24px 6%;", "border-radius:0 0 16px 16px;", "font-size:13px;");
        assertThat(footer.select("a:matchesOwn(^수신 거부$)")).hasSize(unsubscribe);
        assertThat(doc.select("a:matchesOwn(^수신 거부$)")).hasSize(2 * unsubscribe);
    }

    @Test
    void 옛_색을_부르지_않는다() {
        allMails().forEach((name, html) -> {
            for (String token : OLD_TOKENS) {
                assertThat(html).as(name + " " + token).doesNotContain(c(token));
            }
        });
    }

    @Test
    void 글자와_바탕_쌍은_모두_대비_표_안에_있다() {
        allMails()
                .forEach(
                        (name, html) -> assertThat(unlistedPairs(html)).as(name).isEmpty());
    }

    @Test
    void 표_밖의_글자와_바탕_쌍을_잡는다() {
        assertThat(unlistedPairs("<table><tr><td style=\"background-color:" + c("card") + ";\"><p style=\"color:"
                        + c("star") + ";\">글자</p></td></tr></table>"))
                .containsExactly("star/card 글자");
    }

    @Test
    void 링크_문구에_화살표가_없다() {
        allMails()
                .forEach(
                        (name, html) -> assertThat(Jsoup.parse(html).select("a").eachText())
                                .as(name)
                                .isNotEmpty()
                                .noneMatch(text -> text.contains("→") || text.contains("↗")));
    }

    /** {@code bgcolor}와 {@code style}의 바탕색이 다르면 메일 앱마다 다른 색으로 보인다(DESIGN.md §8). */
    @Test
    void bgcolor와_style의_바탕색은_같은_값이다() {
        allMails().forEach((name, html) -> {
            assertThat(Jsoup.parse(html).select("[bgcolor]")).as(name).isNotEmpty();
            assertThat(mismatchedBackgrounds(html)).as(name).isEmpty();
        });
    }

    @Test
    void bgcolor와_다르거나_빠진_style_바탕색을_잡는다() {
        String story = c("story");
        String card = c("card");
        assertThat(mismatchedBackgrounds("<table><tr><td bgcolor=\"" + story + "\" style=\"background-color:" + card
                        + ";\">다름</td><td bgcolor=\"" + story + "\" style=\"padding:0;\">빠짐</td><td bgcolor=\"" + story
                        + "\" style=\"background-color:" + story + ";\">같음</td></tr></table>"))
                .containsExactly("story/card 다름", "story/없음 빠짐");
    }

    /** {@code bgcolor}가 있는 요소 가운데 자기 {@code style}의 바탕색이 다르거나 없는 것. */
    private static List<String> mismatchedBackgrounds(String html) {
        List<String> out = new ArrayList<>();
        for (Element e : Jsoup.parse(html).select("[bgcolor]")) {
            Matcher m = BACKGROUND.matcher(e.attr("style"));
            String background = m.find() ? m.group(1) : "";
            if (!background.equals(e.attr("bgcolor"))) {
                out.add(token(e.attr("bgcolor")) + "/" + token(background) + " " + e.text());
            }
        }
        return out;
    }

    /** 보이는 글자마다 가장 가까운 조상의 글자색·바탕색 쌍을 토큰 이름으로 바꿔, {@link #PAIRS}에 없는 것만 돌려준다. */
    private static List<String> unlistedPairs(String html) {
        List<String> out = new ArrayList<>();
        for (Element e : Jsoup.parse(html).body().getAllElements()) {
            if (e.ownText().isBlank() || e.attr("style").startsWith("display:none;")) {
                continue;
            }
            String pair = token(nearest(e, COLOR)) + "/" + token(nearest(e, BACKGROUND));
            if (!PAIRS.contains(pair)) {
                out.add(pair + " " + e.ownText());
            }
        }
        return out;
    }

    private static String nearest(Element start, Pattern property) {
        for (Element e = start; e != null; e = e.parent()) {
            Matcher m = property.matcher(e.attr("style"));
            if (m.find()) {
                return m.group(1);
            }
        }
        return "";
    }

    private static String token(String value) {
        return ROLES.light().entrySet().stream()
                .filter(e -> e.getValue().equals(value))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse("없음");
    }
}
