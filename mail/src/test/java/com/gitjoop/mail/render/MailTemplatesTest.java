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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.HtmlUtils;

/**
 * FE-004·FE-005 수용 기준: 매일 메일·인증 메일·운영자 알림 템플릿 (04-ui-design.md §4, 03-frontend-stack.md §4).
 *
 * <p>FE-005: core의 DigestView·RepoCardView에서 "#41로 삭제" 필드는 쓰지 않는다(BE-016이 지움). 구조 검사는
 * §3 새 모양 record({@link TopTenDigest})로 하고, SampleViews는 남는 필드만 읽는다.
 */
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
                "error", "preview-text", "preview-bg"};
        Map<String, String> light = new LinkedHashMap<>();
        for (int i = 0; i < tokens.length; i++) {
            light.put(tokens[i], String.format("#0000%02x", i + 1));
        }
        light.put("accent", accent);
        return new ThemeView(light, Map.of(), "web-font", "mail-font", "깃줍");
    }

    String daily(Object digest, String ext) {
        return daily(digest, ext, THEME);
    }

    String daily(Object digest, String ext, ThemeView theme) {
        return renderer.render("mail/daily." + ext,
                Map.of("digest", digest, "unsubscribeUrl", UNSUBSCRIBE_URL, "site", SITE, "theme", theme));
    }

    static List<RepoCardView> allCards(DigestView d) {
        return d.top10();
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

    /** 보이는 글자의 공백(줄바꿈·nbsp 포함)을 한 칸으로 줄인 것. */
    static String flatText(String html) {
        return visibleText(html).replaceAll("[\\s\u00a0]+", " ").trim();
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
            TopTenDigest.Digest digest = TopTenDigest.sample();
            String out = ext.equals("html") ? visibleText(daily(digest, ext)) : daily(digest, ext);
            for (TopTenDigest.Card card : digest.top10()) {
                assertThat(out).contains(card.fullName(), card.rankLabel(), card.todayStars(), card.totalStars());
                if (card.kind() == CardKind.FULL) {
                    for (String s : new String[] {card.hook(), card.oneLiner(), card.reason(), card.ageLabel(),
                            card.streakLabel()}) {
                        if (s != null) {
                            assertThat(out).contains(s);
                        }
                    }
                }
            }
            // reason이 null인 카드는 reason 블록이 없다: 블록 제목 수 = reason 있는 FULL 카드 수
            long withReason = digest.top10().stream().filter(c -> c.reason() != null).count();
            assertThat(count(out, "왜 주목받나요?")).isEqualTo((int) withReason).isLessThan(
                    (int) digest.top10().stream().filter(c -> c.kind() == CardKind.FULL).count());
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
            TopTenDigest.Digest other = TopTenDigest.sample().withPreheader("오늘의 1위: acme/<turbo>&lint");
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
                if (card.kind() == CardKind.FULL) {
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
                if (card.kind() == CardKind.FULL) {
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
        void 순위_변화_색은_UP_DOWN_SAME으로_고른다() {
            // 04-ui-design.md §8.3: UP → up, DOWN → down, SAME → text-muted
            String html = daily(TopTenDigest.sample(), "html");
            Map<String, String> c = THEME.light();
            assertThat(html).containsPattern("color:" + c.get("up") + ";\">▲2<");
            assertThat(html).containsPattern("color:" + c.get("down") + ";\">▼1<");
            assertThat(html).containsPattern("color:" + c.get("text-muted") + ";\">–<");
            assertThat(html).containsPattern("color:" + c.get("up") + ";\">▲1<"); // 짧은 소개 한 줄도 같은 색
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

    /** FE-005 수용 기준: "오늘의 탑10" 한 목록 (04-ui-design.md §4.1·§4.2·§4.4·§5.2). */
    @Nested
    class 탑10_한_목록 {

        static final List<String> GONE = List.of("새로 등장한 레포", "계속 머무는 레포", "아직 분석하지 못한 레포");

        /** 순위 행: HTML 보이는 글자에서 n위가 처음 나오는 곳. rankLabel 외에 "n위"가 나오는 글자는 fixture에 없다. */
        static int rankAt(String out, TopTenDigest.Card card) {
            int at = out.indexOf(card.rankLabel() + " ");
            assertThat(at).as(card.rankLabel()).isNotNegative();
            return at;
        }

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void digest_full_미리_보기는_오늘의_탑10_섹션_하나에_순위순이다(String ext) {
            // §3.1 digest=full 시나리오 (미리 보기 주소와 같은 SampleViews 값)
            DigestView digest = samples.digest("full");
            String out = ext.equals("html") ? flatText(daily(digest, ext)) : daily(digest, ext);
            assertThat(count(out, "오늘의 탑10")).isEqualTo(1);
            for (String gone : GONE) {
                assertThat(out).doesNotContain(gone);
            }
            // 유형 배지 글자(탑10·신규·재등장)가 없다. "오늘의 탑10"·"n일 연속 탑10"·"오늘 처음 탑10" 밖의 '탑10'이 없다.
            assertThat(out.replace("오늘의 탑10", "").replaceAll("(연속|처음) 탑10", ""))
                    .doesNotContain("탑10").doesNotContain("신규").doesNotContain("재등장");
            // 모든 소개 행이 섹션 안에 순위순으로 나온다
            int section = out.indexOf("오늘의 탑10");
            int footer = out.indexOf("지난 메일 모아 보기");
            int prev = section;
            for (RepoCardView card : digest.top10()) {
                int at = out.indexOf(ext.equals("html") ? card.fullName() : card.githubUrl(), prev);
                assertThat(at).as(card.fullName()).isGreaterThan(prev).isLessThan(footer);
                prev = at;
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void 전체_소개_카드와_짧은_소개_한_줄이_순위대로_섞인다(String ext) {
            TopTenDigest.Digest digest = TopTenDigest.sample();
            String out = ext.equals("html") ? flatText(daily(digest, ext)) : daily(digest, ext);
            assertThat(count(out, "오늘의 탑10")).isEqualTo(1);
            for (String gone : GONE) {
                assertThat(out).doesNotContain(gone);
            }
            int prev = out.indexOf("오늘의 탑10");
            for (TopTenDigest.Card card : digest.top10()) {
                int at = rankAt(out, card);
                assertThat(at).as(card.rankLabel()).isGreaterThan(prev);
                prev = at;
            }
            assertThat(prev).isLessThan(out.indexOf("지난 메일 모아 보기"));
            // 짧은 소개(3위)는 2위 카드와 4위 카드 사이, 그 순위 자리에 한 줄
            assertThat(out.indexOf("owner/repo-3")).isBetween(out.indexOf("owner/repo-2"), out.indexOf("owner/repo-4"));
        }

        @Test
        void 머리말에는_오늘_주운_레포_N개만_있고_섹션별_개수_요약이_없다() {
            TopTenDigest.Digest digest = TopTenDigest.sample();
            String html = flatText(daily(digest, "html"));
            String header = html.substring(html.indexOf(digest.dateLabel()), html.indexOf("오늘의 탑10")).trim();
            assertThat(header).isEqualTo(digest.dateLabel() + " 오늘 주운 레포 " + digest.totalCount() + "개 수신 거부");

            String text = daily(digest, "txt");
            assertThat(text.substring(0, text.indexOf("━━ 오늘의 탑10"))).isEqualTo(
                    "깃줍 · " + digest.dateLabel() + "\n오늘 주운 레포 10개\n수신 거부: " + UNSUBSCRIBE_URL + "\n\n");
            // digest=full 미리 보기도 같은 모양 (N = totalCount)
            DigestView full = samples.digest("full");
            String fullText = daily(full, "txt");
            assertThat(fullText.substring(fullText.indexOf("오늘 주운 레포"), fullText.indexOf("━━ 오늘의 탑10")))
                    .isEqualTo("오늘 주운 레포 " + full.totalCount() + "개\n수신 거부: " + UNSUBSCRIBE_URL + "\n\n");
        }

        @Test
        void rankChange가_null이면_카드와_한_줄에_변화_표기가_없다() {
            TopTenDigest.Digest digest = TopTenDigest.sample();
            String html = daily(digest, "html");
            // 4위(전체 소개)·7위(한 줄): 순위 칸이 순위 글자로 바로 끝난다. 빈 span·nbsp·괄호·기호 없음
            assertThat(html).containsPattern("<span\\s+style=\"font-weight:bold;\">4위</span></td>")
                    .containsPattern("<span\\s+style=\"font-weight:bold;\">7위</span></td>")
                    .doesNotContain("()").doesNotContain("<span style=\"color:" + THEME.light().get("text-muted") + ";\"></span>");
            String flat = flatText(html);
            assertThat(flat).contains("총 45.2k 4위 오늘 처음 탑10 이야기 제목 4")
                    .contains("자세히 보기 → 7위 owner/repo-7 ★ 오늘 +410 · 총 1,251 8위");

            String text = daily(digest, "txt");
            assertThat(text).contains("\n4위 · 오늘 처음 탑10\n")
                    .contains("\n7위 owner/repo-7 · ★ 오늘 +410 · 총 1,251\n")
                    .doesNotContain("()").doesNotContain("4위 ·  ").doesNotContain("7위  ");
        }

        @Test
        void 짧은_소개_한_줄은_순위_변화_이름_오늘_스타_총_스타만_있다() {
            TopTenDigest.Digest digest = TopTenDigest.sample();
            String html = daily(digest, "html");
            String flat = flatText(html);
            // 2위 카드의 "자세히 보기 →" 바로 뒤가 3위 한 줄, 그 바로 뒤가 4위 카드
            assertThat(flat).contains("자세히 보기 → 3위 ▲1 owner/repo-3 ★ 오늘 +2,104 · 총 45.2k 4위 ");
            assertThat(html).containsPattern("<a\\s+href=\"https://github.com/owner/repo-3\"[^>]*>owner/repo-3</a>");

            String text = daily(digest, "txt");
            assertThat(text).contains("\n3위 ▲1 owner/repo-3 · ★ 오늘 +2,104 · 총 45.2k\n  https://github.com/owner/repo-3\n");
            // 한 줄 레포의 연속 탑10 문구·나이·자세히 보기는 없다
            for (String out : List.of(flat, text)) {
                for (String streak : TopTenDigest.SHORT_STREAKS) {
                    assertThat(out).doesNotContain(streak);
                }
                assertThat(out).doesNotContain("3년 차").doesNotContain(digest.top10().get(2).detailUrl());
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void 전체_소개_카드에는_연속_탑10_표시가_있다(String ext) {
            TopTenDigest.Digest digest = TopTenDigest.sample();
            String out = ext.equals("html") ? flatText(daily(digest, ext)) : daily(digest, ext);
            String sep = ext.equals("html") ? " " : " · ";
            assertThat(out).contains("1위 ▲2" + sep + "3일 연속 탑10", "2위 ▼1" + sep + "5일 연속 탑10",
                    "4위" + (ext.equals("html") ? " " : " · ") + "오늘 처음 탑10", "10위 –" + sep + "8일 연속 탑10");
            long fullCards = digest.top10().stream().filter(c -> c.kind() == CardKind.FULL).count();
            assertThat(count(out, "연속 탑10") + count(out, "오늘 처음 탑10")).isEqualTo((int) fullCards);
        }

        /** 05-tickets.md §3에서 "git-joop/gitjoop-docs#41로 삭제"인 필드·값. */
        static final Pattern DELETED_FIELDS = Pattern.compile("\\b(badges?|releaseLabel|changeSummary|countSummary"
                + "|top10Count|newCount|stayingCount|newRepos|unanalyzed|staying|BadgeView"
                + "|CHANGE|UNANALYZED|NEW|REENTRY)\\b");

        @Test
        void 메일_템플릿에_삭제된_필드_이름과_배지_토큰이_없다() throws IOException {
            for (String template : TEMPLATES) {
                assertThat(source(template)).as(template).doesNotContainPattern(DELETED_FIELDS)
                        .doesNotContain("badge");
            }
        }
    }
}
