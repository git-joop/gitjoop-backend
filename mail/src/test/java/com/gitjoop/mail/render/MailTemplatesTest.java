package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.sample.AlertSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DetailBlockView;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.InlineSpan;
import com.gitjoop.core.view.OperatorAlertView;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
import com.gitjoop.core.view.ThemeView;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.HtmlUtils;

/**
 * FE-004·FE-005 수용 기준: 정기 메일·인증 메일·운영자 알림 템플릿 (04-ui-design.md §4, 03-frontend-stack.md §4).
 *
 * <p>구조 검사는 core의 실제 DTO({@link DigestView}·{@link RepoCardView})를 {@link DigestSamples}·{@link AlertSamples}로 채워 렌더링한다(BE-025).
 * DTO 칸 이름이 바뀌어 템플릿이 읽지 못하면 렌더링이 실패한다. 순위 변화·짧은 소개 등 경우는 §3.1 표의 digest 시나리오
 * ({@code full}: 6위 짧은 소개, 3위 reason = null, 8위 rankChange = null / {@code small}: 짧은 소개 7개, 8위 짧은 소개의
 * rankChange = null)를 쓴다.
 */
class MailTemplatesTest {

    static final String BASE = "https://gitjoop.test";
    static final String UNSUBSCRIBE_URL = BASE + "/unsubscribe?token=u-123";
    static final String VERIFY_URL = BASE + "/subscribe/verify?token=v-456";
    static final List<String> TEMPLATES = List.of(
            "mail/daily.html",
            "mail/daily.txt",
            "mail/verify.html",
            "mail/verify.txt",
            "mail/operator-alert.txt",
            "mail/fragments/cards.html",
            "mail/fragments/card.txt",
            "mail/fragments/intro.txt",
            "mail/fragments/digest.txt");

    static final SiteView SITE = new SiteView("깃줍", BASE, null, "Resend, Inc.");
    static final ThemeView THEME = theme("#a00001");

    final MailTemplateRenderer renderer = new MailTemplateRenderer();
    final DigestSamples samples = new DigestSamples(BASE);
    final AlertSamples alerts = new AlertSamples();

    static ThemeView theme(String accent) {
        return theme(accent, "#0000bb");
    }

    /** 모든 색 토큰(04-ui-design.md §6, DESIGN.md)에 서로 다른 값을 넣은 테마. */
    static ThemeView theme(String accent, String inkLink) {
        String[] tokens = {
            "bg",
            "surface",
            "paper",
            "text",
            "text-muted",
            "border",
            "divider",
            "accent",
            "on-accent",
            "star",
            "on-star",
            "star-text",
            "link",
            "up",
            "down",
            "error",
            "preview-text",
            "preview-bg",
            "tag",
            "on-tag",
            "mail-page",
            "card",
            "card-line",
            "ink",
            "text-soft",
            "ink-link",
            "story",
            "sky-read"
        };
        Map<String, String> light = new LinkedHashMap<>();
        for (int i = 0; i < tokens.length; i++) {
            light.put(tokens[i], String.format("#0000%02x", i + 1));
        }
        light.put("accent", accent);
        light.put("ink-link", inkLink);
        return new ThemeView(
                light, Map.of(), "display-font", "web-font", "mono-font", "mail-font", "mail-mono-font", "깃줍");
    }

    String daily(Object digest, String ext) {
        return daily(digest, ext, THEME);
    }

    String daily(Object digest, String ext, ThemeView theme) {
        return renderer.render(
                "mail/daily." + ext,
                Map.of("digest", digest, "unsubscribeUrl", UNSUBSCRIBE_URL, "site", SITE, "theme", theme));
    }

    static List<RepoCardView> allCards(DigestView d) {
        return d.newRepos();
    }

    /** preheader만 바꾼 digest. */
    static DigestView withPreheader(DigestView d, String preheader) {
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                preheader,
                d.newCount(),
                d.countLabel(),
                d.newRepos(),
                d.stayRepos(),
                d.emptyHandedFace(),
                d.archiveUrl(),
                d.pageUrl());
    }

    /** 새로 들어온 레포 카드 몇 개의 순위 변화만 바꾼 digest. */
    static DigestView withChanges(DigestView d, Map<Integer, RankTrend> trends) {
        List<RepoCardView> cards = d.newRepos().stream()
                .map(c -> trends.containsKey(c.rank()) ? withChange(c, trends.get(c.rank())) : c)
                .toList();
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                d.newCount(),
                d.countLabel(),
                cards,
                d.stayRepos(),
                d.emptyHandedFace(),
                d.archiveUrl(),
                d.pageUrl());
    }

    private static RepoCardView withChange(RepoCardView c, RankTrend trend) {
        String label = switch (trend) {
            case UP -> "▲2";
            case DOWN -> "▼1";
            case SAME -> "–";
        };
        return new RepoCardView(
                c.kind(),
                c.fullName(),
                c.githubUrl(),
                c.anchorId(),
                c.detailUrl(),
                c.repoLink(),
                c.rank(),
                c.rankLabel(),
                label,
                trend,
                c.face(),
                c.entryTag(),
                c.todayStars(),
                c.totalStars(),
                c.ageLabel(),
                c.hook(),
                c.label(),
                c.oneLiner(),
                c.returnNote(),
                c.easyExplanation(),
                c.reason(),
                c.evidenceText(),
                c.detail(),
                c.detailView());
    }

    /** n위 카드 (rank는 1부터). */
    static RepoCardView card(DigestView d, int rank) {
        return d.newRepos().stream()
                .filter(c -> c.rank() == rank)
                .findFirst()
                .orElseThrow(() -> new AssertionError(rank + "위는 새로 들어온 레포가 아닙니다"));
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

    /** HTML에서 태그를 지운 글자만 (속성 값 제외). 인라인 {@code <span>}은 글자 사이를 띄우지 않으므로 빈칸 없이 지운다(칩 {@code <span>1</span>위}). */
    static String visibleText(String html) {
        return HtmlUtils.htmlUnescape(html.replaceAll("(?s)<!--.*?-->", "")
                .replaceAll("(?s)</?span\\b[^>]*>", "")
                .replaceAll("(?s)<[^>]*>", " "));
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
            assertThat(first).isLessThan(html.indexOf("새로 들어온 레포"));
            assertThat(last).isGreaterThan(html.indexOf("지난 메일 모아 보기"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"full", "preview", "small"})
        void 텍스트도_머리말과_꼬리말_두_곳에_있다(String scenario) {
            String text = daily(samples.digest(scenario), "txt");

            assertThat(count(text, UNSUBSCRIBE_URL)).isEqualTo(2);
            assertThat(text.indexOf(UNSUBSCRIBE_URL)).isLessThan(text.indexOf("새로 들어온 레포"));
            assertThat(text.lastIndexOf(UNSUBSCRIBE_URL)).isGreaterThan(text.indexOf("지난 메일 모아 보기"));
        }
    }

    @Nested
    class 웹_전용_필드 {

        /** 새 형식 자세한 분석의 한 덩어리 글자: 소제목, 단계 이름 (BE-044, gitjoop-docs#178). */
        private static List<String> detailViewNames(DetailView view) {
            List<String> texts = new ArrayList<>();
            for (DetailSectionView section : view.sections()) {
                texts.add(section.heading());
                for (DetailBlockView block : section.blocks()) {
                    for (FlowStepView step : block.steps()) {
                        texts.add(step.name());
                    }
                }
            }
            return texts;
        }

        /** 새 형식 자세한 분석의 조각 글자: 문단, 단계 설명. 조각마다 태그로 나눠 그리면 사이에 공백이 끼므로 공백을 지워 비교한다. */
        private static List<String> detailViewSpanTexts(DetailView view) {
            List<String> texts = new ArrayList<>();
            for (DetailSectionView section : view.sections()) {
                for (DetailBlockView block : section.blocks()) {
                    if (block.hasText()) {
                        texts.add(withoutSpaces(spansText(block.text().spans())));
                    }
                    for (FlowStepView step : block.steps()) {
                        texts.add(withoutSpaces(spansText(step.description())));
                    }
                }
            }
            return texts;
        }

        private static String withoutSpaces(String s) {
            return s.replaceAll("[\\s\u00a0]+", "");
        }

        private static String spansText(List<InlineSpan> spans) {
            return spans.stream().map(InlineSpan::text).collect(Collectors.joining());
        }

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void label_easyExplanation_근거_문구_detail이_없다(String ext) {
            for (String scenario : List.of("full", "preview", "small")) {
                DigestView digest = samples.digest(scenario);
                String out = ext.equals("html") ? visibleText(daily(digest, ext)) : daily(digest, ext);
                List<RepoCardView> full = digest.newRepos().stream()
                        .filter(c -> c.kind() == CardKind.FULL)
                        .toList();
                assertThat(full).isNotEmpty();
                List<String> labels = digest.newRepos().stream()
                        .map(RepoCardView::label)
                        .filter(Objects::nonNull)
                        .toList();
                assertThat(labels).hasSize(scenario.equals("small") ? 0 : 2);
                for (String label : labels) {
                    assertThat(out).doesNotContain(label);
                }
                for (RepoCardView card : full) {
                    assertThat(card.easyParagraphs()).isNotEmpty();
                    for (String paragraph : card.easyParagraphs()) {
                        assertThat(out).doesNotContain(paragraph);
                    }
                    assertThat(card.easyExplanation()).isNotNull();
                    assertThat(out).doesNotContain(card.easyExplanation());
                    assertThat(card.detail() == null)
                            .as("detail·detailView 중 정확히 하나")
                            .isNotEqualTo(card.detailView() == null);
                    if (card.detail() != null) {
                        for (String line : Pattern.compile("\n")
                                .splitAsStream(card.detail())
                                .toList()) {
                            assertThat(out).doesNotContain(line);
                        }
                    } else {
                        for (String text : detailViewNames(card.detailView())) {
                            assertThat(out).doesNotContain(text);
                        }
                        String flat = withoutSpaces(out);
                        for (String text : detailViewSpanTexts(card.detailView())) {
                            assertThat(flat).doesNotContain(text);
                        }
                    }
                    if (card.evidenceText() != null) {
                        assertThat(out).doesNotContain(card.evidenceText());
                    }
                }
                assertThat(out.replace("자세한 분석 보기", ""))
                        .doesNotContain("쉽게 설명하면")
                        .doesNotContain("자세한 분석");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void 메일_노출_필드는_모두_있다(String ext) {
            DigestView digest = samples.digestFull();
            String out = ext.equals("html") ? visibleText(daily(digest, ext)) : daily(digest, ext);
            for (RepoCardView card : digest.newRepos()) {
                assertThat(out).contains(card.fullName(), card.rankLabel(), card.todayStars(), card.totalStars());
                if (card.kind() != CardKind.SHORT) {
                    for (String s : new String[] {
                        card.hook(), card.oneLiner(), card.returnNote(), card.reason(), card.ageLabel()
                    }) {
                        if (s != null) {
                            assertThat(out).contains(s);
                        }
                    }
                }
            }
            for (StayLineView line : digest.stayRepos()) {
                assertThat(out).contains(line.fullName(), line.rankLabel(), line.dayLabel());
            }
            // reason이 null인 카드는 reason 블록이 없다: 블록 제목 수 = reason 있는 카드 수
            // (전체 소개는 "왜 주목받나요?", 다시 돌아온 소개는 "그동안 바뀐 점", 04 §4.5)
            long fullWithReason = digest.newRepos().stream()
                    .filter(c -> c.kind() == CardKind.FULL && c.reason() != null)
                    .count();
            long returnWithReason = digest.newRepos().stream()
                    .filter(c -> c.kind() == CardKind.RETURN && c.reason() != null)
                    .count();
            assertThat(count(out, "왜 주목받나요?")).isEqualTo((int) fullWithReason);
            assertThat(count(out, "그동안 바뀐 점")).isEqualTo((int) returnWithReason).isLessThan((int)
                    digest.newRepos().stream()
                            .filter(c -> c.kind() == CardKind.RETURN)
                            .count());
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
            DigestView other = withPreheader(samples.digestFull(), "오늘의 1위: acme/<turbo>&lint");
            Matcher m = PREHEADER.matcher(daily(other, "html"));
            assertThat(m.find()).isTrue();
            assertThat(m.group(1)).isEqualTo("오늘의 1위: acme/&lt;turbo&gt;&amp;lint");
        }
    }

    @Nested
    class 링크 {

        @Test
        void 레포_이름은_githubUrl_레포_상세_링크는_repoLink이다() {
            DigestView digest = samples.digestFull();
            String html = daily(digest, "html");
            for (RepoCardView card : allCards(digest)) {
                Pattern name = Pattern.compile("<a\\s+href=\"" + Pattern.quote(esc(card.githubUrl())) + "\"[^>]*>"
                        + Pattern.quote(esc(card.fullName())));
                assertThat(name.matcher(html).find()).as(card.fullName()).isTrue();
                Pattern detail = Pattern.compile("<a\\s+href=\""
                        + Pattern.quote(esc(card.repoLink().url())) + "\"[^>]*>"
                        + Pattern.quote(card.repoLink().label()) + "</a>");
                assertThat(detail.matcher(html).results().count())
                        .as(card.fullName() + " 레포 상세 링크")
                        .isEqualTo(1);
            }
            assertThat(html).doesNotContain("자세히 보기");
            // 계속 있는 레포 한 줄의 이름도 GitHub로 간다(04 §4.6, DEC-50)
            for (StayLineView line : digest.stayRepos()) {
                Pattern name = Pattern.compile("<a\\s+href=\"" + Pattern.quote(esc(line.githubUrl())) + "\"[^>]*>"
                        + Pattern.quote(esc(line.fullName())));
                assertThat(name.matcher(html).find()).as(line.fullName()).isTrue();
                assertThat(html).doesNotContain("href=\"" + esc(line.detailUrl()) + "\"");
            }
            // 레포 상세 링크가 GitHub로 가는 일은 없다
            assertThat(Pattern.compile("<a\\s+href=\"https://github.com/[^\"]*\"[^>]*>(자세한 분석 보기|레포 보기)<")
                            .matcher(html)
                            .find())
                    .isFalse();
        }

        @Test
        void 텍스트에도_GitHub_주소와_레포_상세_주소가_있다() {
            DigestView digest = samples.digestFull();
            String text = daily(digest, "txt");
            for (RepoCardView card : allCards(digest)) {
                assertThat(text).contains(card.githubUrl());
                assertThat(text)
                        .contains(
                                card.repoLink().label() + ": " + card.repoLink().url() + "\n");
            }
            for (StayLineView line : digest.stayRepos()) {
                assertThat(text)
                        .contains("  " + line.repoLink().label() + ": "
                                + line.repoLink().url() + "\n")
                        .doesNotContain(line.detailUrl());
            }
            assertThat(text).contains("지난 메일 모아 보기: " + digest.archiveUrl());
        }

        @Test
        void 꼬리말에_아카이브_링크가_있다() {
            DigestView digest = samples.digestFull();
            assertThat(daily(digest, "html"))
                    .containsPattern(
                            "<a\\s+href=\"" + Pattern.quote(esc(digest.archiveUrl())) + "\"[^>]*>지난 메일 모아 보기</a>");
        }
    }

    @Nested
    class 금지_요소 {

        @Test
        void 템플릿에_utext_외부_CSS가_없다() throws IOException {
            for (String template : TEMPLATES) {
                String src = source(template);
                assertThat(src)
                        .as(template)
                        .doesNotContain("th:utext")
                        .doesNotContainPattern("(?i)<link")
                        .doesNotContainPattern("(?i)<style")
                        .doesNotContainPattern("(?i)@import")
                        .doesNotContainPattern("\\[\\("); // TEXT 모드 비이스케이프 인라인도 쓰지 않음
            }
        }

        @Test
        void 템플릿에_색_코드와_글꼴_이름을_직접_쓰지_않는다() throws IOException {
            for (String template : TEMPLATES) {
                String src = source(template);
                assertThat(src)
                        .as(template)
                        .doesNotContainPattern("#[0-9a-fA-F]{3,8}\\b")
                        .doesNotContainPattern("(?i)rgba?\\(")
                        .doesNotContainPattern("(?i)font-family:\\s*[^$\\s]");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"full", "preview", "small"})
        void 렌더링_결과에도_외부_CSS가_없고_그림은_메일_그림_규칙을_지킨다(String scenario) {
            String html = daily(samples.digest(scenario), "html");
            MailDesignTest.assertImagesFollowRules(html, BASE);
            assertThat(html)
                    .doesNotContainPattern("(?i)<link")
                    .doesNotContainPattern("(?i)<style")
                    .doesNotContainPattern("\\sth:[a-z]+=");
        }
    }

    @Nested
    class 레이아웃 {

        @ParameterizedTest
        @ValueSource(strings = {"mail/daily.html", "mail/verify.html"})
        void 표_레이아웃_640px_lang_ko_presentation(String template) {
            String html = template.contains("daily")
                    ? daily(samples.digestFull(), "html")
                    : renderer.render(template, Map.of("verifyUrl", VERIFY_URL, "site", SITE, "theme", THEME));
            assertThat(html).contains("<html lang=\"ko\">");
            assertThat(html)
                    .containsPattern("<table role=\"presentation\" width=\"640\"[^>]*width:100%;max-width:640px");
            assertThat(count(html, "<table ")).isEqualTo(count(html, "<table role=\"presentation\""));
            assertThat(html)
                    .doesNotContainPattern("<(div|td|table|p)[^>]*(?<!max-)width:\\s*(6[0-9]{2}|[7-9][0-9]{2})px");
        }

        @Test
        void 배경색과_글자색을_명시하고_시스템_글꼴을_쓴다() {
            String html = daily(samples.digestFull(), "html");
            Map<String, String> c = THEME.light();
            assertThat(html)
                    .containsPattern("<body style=\"[^\"]*background-color:" + c.get("mail-page") + ";color:"
                            + c.get("ink") + ";font-family:mail-font;");
            assertThat(html).contains("background-color:" + c.get("sky-read"));
            assertThat(html).doesNotContain("web-font");
        }

        @Test
        void 순위_변화_색은_UP_DOWN_SAME으로_고른다() {
            // 04-ui-design.md §8.3: UP → up, DOWN → down, SAME → text-soft
            // digest full에서 순위 변화만 바꿈: 1위 ▲12(UP), 3위 ▼1(DOWN), 5위 –(SAME), 8위 짧은 소개 ▲2(UP)
            DigestView digest =
                    withChanges(samples.digestFull(), Map.of(3, RankTrend.DOWN, 5, RankTrend.SAME, 8, RankTrend.UP));
            assertThat(card(digest, 8).kind()).isEqualTo(CardKind.SHORT);
            assertThat(card(digest, 8).rankChange()).isEqualTo("▲2");
            String html = daily(digest, "html");
            Map<String, String> c = THEME.light();
            assertThat(html).containsPattern("color:" + c.get("up") + ";\">▲12<");
            assertThat(html).containsPattern("color:" + c.get("down") + ";\">▼1<");
            assertThat(html).containsPattern("color:" + c.get("text-soft") + ";\">–<");
            assertThat(html).containsPattern("color:" + c.get("up") + ";\">▲2<"); // 짧은 소개 한 줄도 같은 색
        }
    }

    @Nested
    class 테마 {

        @Test
        void ink_link를_바꾸면_정기_메일의_글자_링크_색이_바뀌고_accent는_쓰지_않는다() {
            String before = daily(samples.digestFull(), "html", theme("#0000aa", "#a00001"));
            String after = daily(samples.digestFull(), "html", theme("#0000aa", "#b00002"));
            int links = Jsoup.parse(before).select("a").size() - 1; // 머리의 수신 거부는 text-soft
            assertThat(links).isGreaterThan(3);
            assertThat(count(before, "color:#a00001;")).isEqualTo(links);
            assertThat(after).doesNotContain("#a00001");
            assertThat(count(after, "color:#b00002;")).isEqualTo(links);
            assertThat(before).doesNotContain("#0000aa");
        }

        @Test
        void accent와_ink_link를_바꾸면_인증_메일의_버튼과_주소_링크_색이_바뀐다() {
            Map<String, Object> before =
                    Map.of("verifyUrl", VERIFY_URL, "site", SITE, "theme", theme("#a00001", "#c00001"));
            Map<String, Object> after =
                    Map.of("verifyUrl", VERIFY_URL, "site", SITE, "theme", theme("#b00002", "#d00002"));
            String b = renderer.render("mail/verify.html", before);
            String a = renderer.render("mail/verify.html", after);
            assertThat(count(b, "#a00001")).isEqualTo(2); // 버튼 배경 style·bgcolor
            assertThat(count(b, "#c00001")).isEqualTo(1); // 주소 링크
            assertThat(a).doesNotContain("#a00001", "#c00001");
            assertThat(count(a, "#b00002")).isEqualTo(2);
            assertThat(count(a, "#d00002")).isEqualTo(1);
        }

        @Test
        void 실제_theme_yml로_렌더링된다() {
            ThemeView real = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));
            String html = daily(samples.digestPreview(), "html", real);
            assertThat(html)
                    .contains("background-color:" + real.light().get("mail-page"))
                    .contains("color:" + real.light().get("ink-link"));
            String verify =
                    renderer.render("mail/verify.html", Map.of("verifyUrl", VERIFY_URL, "site", SITE, "theme", real));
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
            assertThat(html)
                    .contains("color:" + THEME.light().get("on-accent"))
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
            OperatorAlertView alert = alerts.alert(type);
            String text = renderer.render("mail/operator-alert.txt", Map.of("alert", alert, "site", SITE));
            assertThat(text).contains("종류: " + type.label(), "날짜: 2026-11-25", alert.message());
            assertThat(text).doesNotContain("[[").doesNotContain("${");
        }
    }

    /**
     * FE-005 수용 기준: 순위순 목록 (04-ui-design.md §4.1·§4.2·§4.4·§5.2). FE-027(06 §6-2): "오늘의 탑10" 한 목록 → "새로 들어온 레포"·"계속
     * 있는 레포" 두 구역, 각 구역 안 순위순 (04 §4.1, DEC-6).
     */
    @Nested
    class 탑10_한_목록 {

        static final List<String> GONE = List.of("오늘의 탑10", "새로 등장한 레포", "계속 머무는 레포", "아직 분석하지 못한 레포");

        /**
         * 순위 행: n위가 처음 나오는 곳. DigestSamples에서 rankLabel 외의 "n위"는 "1위로", "3위로", "1위→2위"처럼 뒤에 글자가 붙어 걸리지
         * 않는다. 텍스트에서 변화 표기가 없는 전체 소개 카드는 "n위"로 줄이 끝난다.
         */
        static int rankAt(String out, String rankLabel) {
            Matcher m = Pattern.compile("(?<![0-9])" + rankLabel + "(?=[ \\n])").matcher(out);
            int at = m.find() ? m.start() : -1;
            assertThat(at).as(rankLabel).isNotNegative();
            return at;
        }

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void digest_full_미리_보기는_새로_들어온_레포와_계속_있는_레포_두_구역에_각각_순위순이다(String ext) {
            // §3.1 digest=full 시나리오 (미리 보기 주소와 같은 DigestSamples 값)
            DigestView digest = samples.digest("full");
            String out = ext.equals("html") ? flatText(daily(digest, ext)) : daily(digest, ext);
            assertThat(count(out, "새로 들어온 레포")).isEqualTo(1);
            assertThat(count(out, "계속 있는 레포")).isEqualTo(1);
            for (String gone : GONE) {
                assertThat(out).doesNotContain(gone);
            }
            // 유형 배지 글자(탑10·신규·재등장)도, 연속 탑10 문구도 없다. 돌아온 안내(returnNote) 밖의 '탑10'이 없다.
            String withoutNotes = out;
            for (RepoCardView card : digest.newRepos()) {
                if (card.returnNote() != null) {
                    withoutNotes = withoutNotes.replace(card.returnNote(), "");
                }
            }
            assertThat(withoutNotes).doesNotContain("탑10").doesNotContain("신규").doesNotContain("재등장");
            // 새로 들어온 레포 4개(1·3·5·8위)가 첫 구역에, 계속 있는 레포 6개가 둘째 구역에 순위순으로 나온다
            assertThat(digest.newRepos()).extracting(RepoCardView::rank).containsExactly(1, 3, 5, 8);
            assertThat(digest.stayRepos()).hasSize(6);
            int prev = out.indexOf("새로 들어온 레포");
            int stay = out.indexOf("계속 있는 레포");
            int footer = out.indexOf("지난 메일 모아 보기");
            for (RepoCardView card : digest.newRepos()) {
                int at = out.indexOf(ext.equals("html") ? card.fullName() : card.githubUrl(), prev);
                assertThat(at).as(card.fullName()).isGreaterThan(prev).isLessThan(stay);
                prev = at;
            }
            prev = stay;
            for (StayLineView line : digest.stayRepos()) {
                int at = out.indexOf(line.fullName(), prev);
                assertThat(at).as(line.fullName()).isGreaterThan(prev).isLessThan(footer);
                prev = at;
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void 전체_소개_카드와_짧은_소개_한_줄이_순위대로_섞인다(String ext) {
            DigestView digest = samples.digestFull();
            String out = ext.equals("html") ? flatText(daily(digest, ext)) : daily(digest, ext);
            for (String gone : GONE) {
                assertThat(out).doesNotContain(gone);
            }
            int prev = out.indexOf("새로 들어온 레포");
            for (RepoCardView card : digest.newRepos()) {
                int at = rankAt(out, card.rankLabel());
                assertThat(at).as(card.rankLabel()).isGreaterThan(prev);
                prev = at;
            }
            assertThat(prev).isLessThan(out.indexOf("계속 있는 레포"));
            // 짧은 소개(8위)는 5위 카드 뒤, 그 순위 자리에 한 줄 (뒤로 모으지 않음: digest small의 3위 짧은 소개는 6위 앞)
            assertThat(card(digest, 8).kind()).isEqualTo(CardKind.SHORT);
            assertThat(out.indexOf(card(digest, 8).fullName()))
                    .isBetween(out.indexOf(card(digest, 5).fullName()), out.indexOf("계속 있는 레포"));
            DigestView small = samples.digestSmall();
            String smallOut = ext.equals("html") ? flatText(daily(small, ext)) : daily(small, ext);
            assertThat(card(small, 3).kind()).isEqualTo(CardKind.SHORT);
            assertThat(smallOut.indexOf(card(small, 3).fullName()))
                    .isBetween(
                            smallOut.indexOf(card(small, 1).fullName()),
                            smallOut.indexOf(card(small, 6).fullName()));
        }

        @Test
        void 머리말에는_countLabel만_있고_섹션별_개수_요약이_없다() {
            DigestView digest = samples.digestFull();
            String html = flatText(daily(digest, "html"));
            String header = html.substring(html.indexOf("수신 거부"), html.indexOf("새로 들어온 레포"))
                    .trim();
            assertThat(header).isEqualTo("수신 거부 " + digest.dateLabel() + " 오늘 주운 레포 4개");

            String text = daily(digest, "txt");
            assertThat(text.substring(0, text.indexOf("━━ 새로 들어온 레포")))
                    .isEqualTo("깃줍 · " + digest.dateLabel() + "\n오늘 주운 레포 4개\n수신 거부: " + UNSUBSCRIBE_URL + "\n\n");
            // digest=small 미리 보기도 같은 모양 (countLabel)
            DigestView small = samples.digest("small");
            String smallText = daily(small, "txt");
            assertThat(smallText.substring(smallText.indexOf("오늘 주운 레포"), smallText.indexOf("━━ 새로 들어온 레포")))
                    .isEqualTo(small.countLabel() + "\n수신 거부: " + UNSUBSCRIBE_URL + "\n\n");
        }

        @Test
        void rankChange가_null이면_카드와_한_줄에_변화_표기가_없다() {
            // 카드: digest full 3위 다시 돌아온 소개, 짧은 소개 한 줄: digest small 8위 (둘 다 rankChange = null)
            DigestView full = samples.digestFull();
            DigestView small = samples.digestSmall();
            RepoCardView fullCard = card(full, 3);
            RepoCardView line = card(small, 8);
            RepoCardView lineBefore = card(small, 6);
            assertThat(fullCard.kind()).isEqualTo(CardKind.RETURN);
            assertThat(line.kind()).isEqualTo(CardKind.SHORT);
            assertThat(fullCard.rankChange()).isNull();
            assertThat(line.rankChange()).isNull();

            String fullHtml = daily(full, "html");
            String smallHtml = daily(small, "html");
            // 순위 칸이 순위 글자(다시 돌아온 레포는 태그)로 바로 끝난다. 빈 span·nbsp·괄호·기호 없음
            String muted = "color:" + THEME.light().get("text-soft") + ";\"></span>";
            assertThat(fullHtml)
                    .containsPattern(">3위</span></td>\\s*<td[^>]*><span[^>]*>다시 왔어요</span></td>\\s*</tr>")
                    .doesNotContain("()")
                    .doesNotContain(muted);
            assertThat(smallHtml)
                    .containsPattern(">8위</span></td>\\s*</tr>")
                    .doesNotContain("()")
                    .doesNotContain(muted);
            assertThat(flatText(fullHtml)).contains("자세한 분석 보기 3위 다시 왔어요 " + fullCard.hook());
            assertThat(flatText(smallHtml))
                    .contains("총 " + lineBefore.totalStars() + " 레포 보기 8위 " + line.fullName() + " 오늘 "
                            + line.todayStars() + " 총 " + line.totalStars() + " 레포 보기 계속 있는 레포");

            String fullText = daily(full, "txt");
            String smallText = daily(small, "txt");
            assertThat(fullText).contains("\n3위 다시 왔어요\n").doesNotContain("()").doesNotContain("3위 ·  ");
            assertThat(smallText)
                    .contains(
                            "\n8위 " + line.fullName() + "  오늘 " + line.todayStars() + "  총 " + line.totalStars() + "\n")
                    .doesNotContain("()")
                    .doesNotContain("8위  ");
        }

        @Test
        void 짧은_소개_한_줄은_순위_변화_이름_오늘_스타_총_스타_레포_상세_링크만_있다() {
            DigestView digest = samples.digestSmall();
            RepoCardView line = card(digest, 3);
            assertThat(line.kind()).isEqualTo(CardKind.SHORT);
            assertThat(line.entryTag()).isNull();
            assertThat(card(digest, 1).kind()).isEqualTo(CardKind.FULL);
            assertThat(card(digest, 6).kind()).isEqualTo(CardKind.SHORT);
            String row = line.rankLabel() + " " + line.rankChange() + " " + line.fullName();
            String stars = "오늘 " + line.todayStars() + " 총 " + line.totalStars();
            String textStars = "오늘 " + line.todayStars() + "  총 " + line.totalStars();
            String html = daily(digest, "html");
            String flat = flatText(html);
            // 1위 카드의 링크 바로 뒤가 3위 한 줄, 그 바로 뒤가 6위 한 줄
            assertThat(flat).contains("자세한 분석 보기 " + row + " " + stars + " 레포 보기 6위 ");
            assertThat(html)
                    .containsPattern("<a\\s+href=\"" + Pattern.quote(esc(line.githubUrl())) + "\"[^>]*>"
                            + Pattern.quote(esc(line.fullName())) + "</a>");

            String text = daily(digest, "txt");
            assertThat(text)
                    .contains("\n" + row + "  " + textStars + "\n  " + line.githubUrl() + "\n  레포 보기: "
                            + line.repoLink().url() + "\n");
            // 한 줄 레포의 나이·날짜별 상세 주소는 없다 (연속 탑10 문구는 아래 테스트)
            assertThat(line.ageLabel()).isNotNull();
            for (String out : List.of(flat, text)) {
                assertThat(out).doesNotContain(line.ageLabel()).doesNotContain(line.detailUrl());
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"html", "txt"})
        void 전체_소개_카드와_짧은_소개_한_줄_어디에도_연속_탑10_문구가_없다(String ext) {
            // 04 §4.2·§4.4, gitjoop-docs#49: 전체 소개가 많은 날(full)과 짧은 소개가 많은 날(small) 모두
            for (String out : List.of(daily(samples.digest("full"), ext), daily(samples.digest("small"), ext))) {
                String shown = ext.equals("html") ? flatText(out) : out;
                assertThat(shown).doesNotContain("연속 탑10").doesNotContain("처음 탑10");
            }
        }

        /**
         * 05-tickets.md §3에서 "git-joop/gitjoop-docs#41로 삭제"인 필드·값과 FE-027이 지운 옛 필드(top10·totalCount). releaseLabel·newCount·newRepos는
         * DEC-6(gitjoop-docs#217)으로 다시 쓰는 칸이라 뺐다(06 §6-2).
         */
        static final Pattern DELETED_FIELDS = Pattern.compile("\\b(badges?|changeSummary|countSummary"
                + "|top10Count|stayingCount|unanalyzed|staying|streakLabel|BadgeView|top10|totalCount"
                + "|CHANGE|UNANALYZED|NEW|REENTRY)\\b");

        @Test
        void 메일_템플릿에_삭제된_필드_이름과_배지_토큰이_없다() throws IOException {
            for (String template : TEMPLATES) {
                assertThat(source(template))
                        .as(template)
                        .doesNotContainPattern(DELETED_FIELDS)
                        .doesNotContain("badge");
            }
        }
    }
}
