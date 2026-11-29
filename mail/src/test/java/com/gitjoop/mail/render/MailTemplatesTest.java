package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.OperatorAlertView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.core.view.sample.SampleViews;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.HtmlUtils;

/** FE-004 수용 기준: 매일 메일·인증 메일·운영자 알림 템플릿 (04-ui-design.md §4, 03-frontend-stack.md §4). */
class MailTemplatesTest {

    static final String BASE = "https://gitjoop.test";
    static final String UNSUBSCRIBE_URL = BASE + "/unsubscribe?token=u-123";
    static final String VERIFY_URL = BASE + "/subscribe/verify?token=v-456";
    static final List<String> TEMPLATES = List.of("mail/daily.html", "mail/daily.txt", "mail/verify.html",
            "mail/verify.txt", "mail/operator-alert.txt", "mail/fragments/cards.html", "mail/fragments/card.txt");

    static final SiteView SITE = new SiteView("깃줍", BASE, null, "Resend, Inc.");
    static final ThemeView THEME = theme("#a00001");

    final MailTemplateRenderer renderer = new MailTemplateRenderer();
    final SampleViews samples = new SampleViews(BASE);

    /** 모든 색 토큰(04-ui-design.md §6)에 서로 다른 값을 넣은 테마. */
    static ThemeView theme(String accent) {
        String[] tokens = {"bg", "surface", "text", "text-muted", "border", "accent", "on-accent", "up", "down",
                "badge-top10-text", "badge-top10-bg", "badge-new-text", "badge-new-bg", "badge-reentry-text",
                "badge-reentry-bg", "error", "preview-text", "preview-bg"};
        Map<String, String> light = new LinkedHashMap<>();
        for (int i = 0; i < tokens.length; i++) {
            light.put(tokens[i], String.format("#0000%02x", i + 1));
        }
        light.put("accent", accent);
        return new ThemeView(light, Map.of(), "web-font", "mail-font", "깃줍");
    }

    String daily(DigestView digest, String ext) {
        return daily(digest, ext, THEME);
    }

    String daily(DigestView digest, String ext, ThemeView theme) {
        return renderer.render("mail/daily." + ext,
                Map.of("digest", digest, "unsubscribeUrl", UNSUBSCRIBE_URL, "site", SITE, "theme", theme));
    }

    static List<RepoCardView> allCards(DigestView d) {
        return Stream.of(d.top10(), d.newRepos(), d.unanalyzed(), d.staying()).flatMap(List::stream).toList();
    }

    static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + needle.length())) {
            n++;
        }
        return n;
    }

    static String esc(String s) {
        return HtmlUtils.htmlEscape(s, "UTF-8");
    }

    /** HTML에서 태그를 지운 글자만 (속성 값 제외). */
    static String visibleText(String html) {
        return HtmlUtils.htmlUnescape(html.replaceAll("(?s)<!--.*?-->", "").replaceAll("(?s)<[^>]*>", " "));
    }

    static String source(String template) throws IOException {
        try (InputStream in = new ClassPathResource("templates/" + template).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Nested
    class 수신_거부_링크 {

        @ParameterizedTest
        @ValueSource(strings = {"full", "preview", "small"})
        void HTML_머리말과_꼬리말_두_곳에_있다(String scenario) {
            String html = daily(samples.digest(scenario), "html");

            assertThat(count(html, "href=\"" + esc(UNSUBSCRIBE_URL) + "\"")).isEqualTo(2);
            // 머리말: 첫 섹션 제목 전, 꼬리말: "지난 메일 모아 보기" 뒤
            int first = html.indexOf(esc(UNSUBSCRIBE_URL));
            int last = html.lastIndexOf(esc(UNSUBSCRIBE_URL));
            assertThat(first).isLessThan(html.indexOf("오늘의 탑10"));
            assertThat(last).isGreaterThan(html.indexOf("지난 메일 모아 보기"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"full", "preview", "small"})
        void 텍스트도_머리말과_꼬리말_두_곳에_있다(String scenario) {
            String text = daily(samples.digest(scenario), "txt");

            assertThat(count(text, UNSUBSCRIBE_URL)).isEqualTo(2);
            assertThat(text.indexOf(UNSUBSCRIBE_URL)).isLessThan(text.indexOf("오늘의 탑10"));
            assertThat(text.lastIndexOf(UNSUBSCRIBE_URL)).isGreaterThan(text.indexOf("지난 메일 모아 보기"));
        }
    }

    @Nested
    class 웹_전용_필드 {

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void easyExplanation_근거_문구_detail이_없다(String ext) {
            for (String scenario : List.of("full", "preview")) {
                DigestView digest = samples.digest(scenario);
                String out = ext.equals("html") ? visibleText(daily(digest, ext)) : daily(digest, ext);
                List<RepoCardView> full = allCards(digest).stream().filter(c -> c.kind() == CardKind.FULL).toList();
                assertThat(full).isNotEmpty();
                for (RepoCardView card : full) {
                    assertThat(card.easyExplanation()).isNotNull();
                    assertThat(out).doesNotContain(card.easyExplanation());
                    assertThat(card.detail()).isNotNull();
                    for (String line : card.detail().split("\n")) {
                        assertThat(out).doesNotContain(line);
                    }
                    if (card.evidenceText() != null) {
                        assertThat(out).doesNotContain(card.evidenceText());
                    }
                }
                assertThat(out).doesNotContain("쉽게 말하면").doesNotContain("자세한 분석");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void 메일_노출_필드는_모두_있다(String ext) {
            DigestView digest = samples.digestFull();
            String out = ext.equals("html") ? visibleText(daily(digest, ext)) : daily(digest, ext);
            for (RepoCardView card : allCards(digest)) {
                assertThat(out).contains(card.fullName(), card.rankLabel(), card.todayStars());
                for (String s : new String[] {card.hook(), card.oneLiner(), card.reason(), card.changeSummary(),
                        card.releaseLabel(), card.ageLabel()}) {
                    if (s != null && card.kind() != CardKind.SHORT) {
                        assertThat(out).contains(s);
                    }
                }
                if (card.kind() == CardKind.SHORT) {
                    assertThat(out).contains(card.streakLabel());
                }
            }
            // reason이 null인 카드는 reason 블록이 없다: 블록 제목 수 = reason 있는 FULL 카드 수
            long withReason = allCards(digest).stream().filter(c -> c.reason() != null).count();
            assertThat(count(out, "왜 주목받나요?")).isEqualTo((int) withReason).isLessThan(
                    (int) allCards(digest).stream().filter(c -> c.kind() == CardKind.FULL).count());
        }
    }

    @Nested
    class 미리보기 {

        static final String BAND = "미리보기 메일이에요 · 구독자에게는 발송되지 않았어요";
        static final Pattern PREHEADER =
                Pattern.compile("<body[^>]*><div\\s+style=\"display:none;[^\"]*\">([^<]*)</div>");

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void 미리보기_띠는_preview에만_있다(String ext) {
            assertThat(daily(samples.digestPreview(), ext)).contains(BAND);
            assertThat(daily(samples.digestFull(), ext)).doesNotContain(BAND).doesNotContain("미리보기");
            assertThat(daily(samples.digestSmall(), ext)).doesNotContain(BAND);
        }

        @Test
        void 미리보기_띠는_머리말_위에_있다() {
            String html = daily(samples.digestPreview(), "html");
            assertThat(html.indexOf(BAND)).isLessThan(html.indexOf("오늘 주운 레포", html.indexOf("<body")));
            String text = daily(samples.digestPreview(), "txt");
            assertThat(text).startsWith("[" + BAND + "]");
        }

        @ParameterizedTest
        @ValueSource(strings = {"full", "preview", "small"})
        void 숨은_preheader는_body_첫_요소이고_digest_preheader이다(String scenario) {
            DigestView digest = samples.digest(scenario);
            String html = daily(digest, "html");

            Matcher m = PREHEADER.matcher(html);
            assertThat(m.find()).as("body 바로 뒤의 숨은 div").isTrue();
            assertThat(HtmlUtils.htmlUnescape(m.group(1))).isEqualTo(digest.preheader());
            assertThat(m.group(0)).contains("max-height:0", "overflow:hidden", "mso-hide:all");
        }

        @Test
        void preheader는_hook이_없을_때의_문구도_그대로_쓴다() {
            DigestView d = samples.digestFull();
            DigestView other = new DigestView(d.date(), d.dateLabel(), d.shortDateLabel(), d.preview(), d.subject(),
                    "오늘의 1위: acme/<turbo>&lint", d.totalCount(), d.top10Count(), d.newCount(), d.stayingCount(),
                    d.countSummary(), d.top10(), d.newRepos(), d.unanalyzed(), d.staying(), d.archiveUrl(), d.pageUrl());
            Matcher m = PREHEADER.matcher(daily(other, "html"));
            assertThat(m.find()).isTrue();
            assertThat(m.group(1)).isEqualTo("오늘의 1위: acme/&lt;turbo&gt;&amp;lint");
        }
    }

    @Nested
    class 링크 {

        @Test
        void 레포_이름은_githubUrl_자세히_보기는_detailUrl이다() {
            DigestView digest = samples.digestFull();
            String html = daily(digest, "html");
            int detailCards = 0;
            for (RepoCardView card : allCards(digest)) {
                Pattern name = Pattern.compile("<a\\s+href=\"" + Pattern.quote(esc(card.githubUrl()))
                        + "\"[^>]*>" + Pattern.quote(esc(card.fullName())));
                assertThat(name.matcher(html).find()).as(card.fullName()).isTrue();
                if (card.kind() == CardKind.FULL || card.kind() == CardKind.CHANGE) {
                    detailCards++;
                    Pattern detail = Pattern.compile("<a\\s+href=\"" + Pattern.quote(esc(card.detailUrl()))
                            + "\"[^>]*>자세히 보기 →</a>");
                    assertThat(detail.matcher(html).find()).as(card.fullName() + " 자세히 보기").isTrue();
                }
            }
            assertThat(count(html, "자세히 보기 →")).isEqualTo(detailCards);
            // 레포 이름 링크가 detailUrl이거나, 자세히 보기가 GitHub로 가는 일은 없다
            assertThat(Pattern.compile("<a\\s+href=\"https://github.com/[^\"]*\"[^>]*>자세히").matcher(html).find())
                    .isFalse();
        }

        @Test
        void 텍스트에도_GitHub_주소와_자세히_보기_주소가_있다() {
            DigestView digest = samples.digestFull();
            String text = daily(digest, "txt");
            for (RepoCardView card : allCards(digest)) {
                assertThat(text).contains(card.githubUrl());
                if (card.kind() == CardKind.FULL || card.kind() == CardKind.CHANGE) {
                    assertThat(text).contains("자세히 보기 → " + card.detailUrl());
                }
            }
            assertThat(text).contains("지난 메일 모아 보기 → " + digest.archiveUrl());
        }

        @Test
        void 꼬리말에_아카이브_링크가_있다() {
            DigestView digest = samples.digestFull();
            assertThat(daily(digest, "html"))
                    .containsPattern("<a\\s+href=\"" + Pattern.quote(esc(digest.archiveUrl())) + "\"[^>]*>지난 메일 모아 보기 →</a>");
        }
    }

    @Nested
    class 금지_요소 {

        @Test
        void 템플릿에_utext_img_외부_CSS가_없다() throws IOException {
            for (String template : TEMPLATES) {
                String src = source(template);
                assertThat(src).as(template)
                        .doesNotContain("th:utext")
                        .doesNotContainPattern("(?i)<img")
                        .doesNotContainPattern("(?i)<link")
                        .doesNotContainPattern("(?i)<style")
                        .doesNotContainPattern("(?i)@import")
                        .doesNotContainPattern("\\[\\(");   // TEXT 모드 비이스케이프 인라인도 쓰지 않음
            }
        }

        @Test
        void 템플릿에_색_코드와_글꼴_이름을_직접_쓰지_않는다() throws IOException {
            for (String template : TEMPLATES) {
                String src = source(template);
                assertThat(src).as(template)
                        .doesNotContainPattern("#[0-9a-fA-F]{3,8}\\b")
                        .doesNotContainPattern("(?i)rgba?\\(")
                        .doesNotContainPattern("(?i)font-family:\\s*[^$\\s]");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"full", "preview", "small"})
        void 렌더링_결과에도_img_외부_CSS가_없다(String scenario) {
            String html = daily(samples.digest(scenario), "html");
            assertThat(html).doesNotContainPattern("(?i)<img").doesNotContainPattern("(?i)<link")
                    .doesNotContainPattern("(?i)<style").doesNotContainPattern("\\sth:[a-z]+=");
        }
    }

    @Nested
    class 레이아웃 {

        @ParameterizedTest
        @ValueSource(strings = {"mail/daily.html", "mail/verify.html"})
        void 표_레이아웃_600px_lang_ko_presentation(String template) {
            String html = template.contains("daily") ? daily(samples.digestFull(), "html")
                    : renderer.render(template, Map.of("verifyUrl", VERIFY_URL, "site", SITE, "theme", THEME));
            assertThat(html).contains("<html lang=\"ko\">");
            assertThat(html).containsPattern("<table role=\"presentation\" width=\"600\"[^>]*max-width:600px");
            assertThat(count(html, "<table ")).isEqualTo(count(html, "<table role=\"presentation\""));
            assertThat(html).doesNotContainPattern("<(div|td|table|p)[^>]*(?<!max-)width:\\s*(6[0-9]{2}|[7-9][0-9]{2})px");
        }

        @Test
        void 배경색과_글자색을_명시하고_시스템_글꼴을_쓴다() {
            String html = daily(samples.digestFull(), "html");
            Map<String, String> c = THEME.light();
            assertThat(html).containsPattern("<body style=\"[^\"]*background-color:" + c.get("bg") + ";color:" + c.get("text")
                    + ";font-family:mail-font;");
            assertThat(html).contains("background-color:" + c.get("surface"));
            assertThat(html).doesNotContain("web-font");
        }

        @Test
        void 빈_섹션은_제목까지_숨긴다() {
            String html = daily(samples.digestSmall(), "html");
            String text = daily(samples.digestSmall(), "txt");
            for (String out : List.of(html, text)) {
                assertThat(out).contains("오늘의 탑10")
                        .doesNotContain("새로 등장한 레포").doesNotContain("계속 머무는 레포")
                        .doesNotContain("아직 분석하지 못한 레포");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void 섹션_순서와_머리말(String ext) {
            DigestView digest = samples.digestFull();
            String out = daily(digest, ext);
            int top10 = out.indexOf("오늘의 탑10");
            int news = out.indexOf("새로 등장한 레포");
            int unanalyzed = out.indexOf("아직 분석하지 못한 레포");
            int staying = out.indexOf("계속 머무는 레포");
            int footer = out.indexOf("지난 메일 모아 보기");
            assertThat(top10).isPositive().isLessThan(news);
            assertThat(news).isLessThan(unanalyzed);
            assertThat(unanalyzed).isLessThan(staying);
            assertThat(staying).isLessThan(footer);
            assertThat(out).contains("오늘 주운 레포 " + digest.totalCount() + "개", digest.dateLabel(),
                    digest.countSummary(), "이 메일은 깃줍을 구독한 분께 보내요.");
            // 카드 순서는 받은 목록 순서(순위순) 그대로
            List<RepoCardView> cards = allCards(digest);
            for (int i = 1; i < cards.size(); i++) {
                assertThat(out.indexOf(cards.get(i - 1).githubUrl())).isLessThan(out.indexOf(cards.get(i).githubUrl()));
            }
        }

        @Test
        void 배지는_글자와_테마_색으로_보인다() {
            String html = daily(samples.digestFull(), "html");
            Map<String, String> c = THEME.light();
            assertThat(html).containsPattern("color:" + c.get("badge-top10-text") + ";background-color:"
                    + c.get("badge-top10-bg") + ";[^\"]*\">탑10<");
            assertThat(html).containsPattern("color:" + c.get("badge-new-text") + ";background-color:"
                    + c.get("badge-new-bg") + ";[^\"]*\">신규<");
            assertThat(html).containsPattern("color:" + c.get("badge-reentry-text") + ";background-color:"
                    + c.get("badge-reentry-bg") + ";[^\"]*\">재등장<");
            assertThat(html).containsPattern("color:" + c.get("up") + ";\">▲2<");
            assertThat(html).containsPattern("color:" + c.get("down") + ";\">▼1<");
        }

        @Test
        void 탑10_안_새_레포_한_줄은_배지를_계속_머무는_한_줄은_순위_변화를_쓴다() {
            String text = daily(samples.digestFull(), "txt");
            assertThat(text).contains("6위 [재등장] old/comeback · 오늘 처음 탑10 · ★ +2,020");
            assertThat(text).contains("4위 ▼1 classic/steady · 3일 연속 탑10 · ★ +2,104");
            assertThat(text).contains("27위 [신규] someone/repo-x · ★ 오늘 +430 · 총 1,250");
        }
    }

    @Nested
    class 테마 {

        @Test
        void accent를_바꾸면_메일의_링크와_로고_점_색이_바뀐다() {
            String before = daily(samples.digestFull(), "html", theme("#a00001"));
            String after = daily(samples.digestFull(), "html", theme("#b00002"));
            int uses = count(before, "#a00001");
            assertThat(uses).isGreaterThan(3);
            assertThat(after).doesNotContain("#a00001");
            assertThat(count(after, "#b00002")).isEqualTo(uses);
        }

        @Test
        void accent를_바꾸면_인증_메일의_버튼_링크_로고_점_색이_바뀐다() {
            Map<String, Object> before = Map.of("verifyUrl", VERIFY_URL, "site", SITE, "theme", theme("#a00001"));
            Map<String, Object> after = Map.of("verifyUrl", VERIFY_URL, "site", SITE, "theme", theme("#b00002"));
            String b = renderer.render("mail/verify.html", before);
            String a = renderer.render("mail/verify.html", after);
            int uses = count(b, "#a00001");
            assertThat(uses).isGreaterThanOrEqualTo(3); // 로고 점, 버튼 배경(style·bgcolor), 주소 링크
            assertThat(a).doesNotContain("#a00001");
            assertThat(count(a, "#b00002")).isEqualTo(uses);
        }

        @Test
        void 실제_theme_yml로_렌더링된다() {
            ThemeView real = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));
            String html = daily(samples.digestPreview(), "html", real);
            assertThat(html).contains("background-color:" + real.light().get("bg"))
                    .contains("color:" + real.light().get("accent"));
            String verify = renderer.render("mail/verify.html",
                    Map.of("verifyUrl", VERIFY_URL, "site", SITE, "theme", real));
            assertThat(verify).contains(esc(VERIFY_URL));
        }
    }

    @Nested
    class 인증_메일 {

        Map<String, Object> model() {
            return Map.of("verifyUrl", VERIFY_URL, "site", SITE, "theme", THEME);
        }

        @Test
        void HTML은_인증_주소로_가는_버튼과_주소를_보여준다() {
            String html = renderer.render("mail/verify.html", model());
            assertThat(count(html, "href=\"" + esc(VERIFY_URL) + "\"")).isEqualTo(2);
            assertThat(visibleText(html)).contains("구독 인증을 완료해 주세요", VERIFY_URL, "24시간");
            assertThat(html).contains("color:" + THEME.light().get("on-accent"))
                    .contains("background-color:" + THEME.light().get("accent"));
        }

        @Test
        void 텍스트는_인증_주소를_그대로_담는다() {
            String text = renderer.render("mail/verify.txt", model());
            assertThat(text).contains(VERIFY_URL + "\n").contains("24시간").startsWith("깃줍 구독 인증");
        }
    }

    @Nested
    class 운영자_알림 {

        @ParameterizedTest
        @EnumSource(AlertType.class)
        void 종류_날짜_내용을_담는다(AlertType type) {
            OperatorAlertView alert = samples.alert(type);
            String text = renderer.render("mail/operator-alert.txt", Map.of("alert", alert, "site", SITE));
            assertThat(text).contains("종류: " + type.label(), "날짜: 2026-11-25", alert.message());
            assertThat(text).doesNotContain("[[").doesNotContain("${");
        }
    }
}
