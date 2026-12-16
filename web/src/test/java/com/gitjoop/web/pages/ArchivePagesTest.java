package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.web.WebSliceTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-002 수용 기준: 아카이브 화면 W1(home)·W8(archive-list)·W9(archive-detail)·W10(repo). */
@WebSliceTest
class ArchivePagesTest {

    static final Path PAGES = Path.of("src/main/resources/templates/pages");
    /** 화면 템플릿과, 그 화면이 부르는 digest·카드 조각(06 FS-4로 pages/archive-detail에서 옮김). */
    static final List<String> TEMPLATES =
            List.of("home", "archive-list", "archive-detail", "repo", "../fragments/digest", "../fragments/card");

    @Autowired
    MockMvc mvc;

    final DigestSamples samples = new DigestSamples("https://gitjoop.test");
    final ArchiveSamples archives = new ArchiveSamples("https://gitjoop.test");
    final RepoPageSamples repoPages = new RepoPageSamples("https://gitjoop.test");

    String render(String page, String scenario) throws Exception {
        return mvc.perform(get(ArchivePageProbeController.PATH + page).param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    /** 이 티켓 4개 화면의 §3.1 시나리오 전부. */
    static Stream<Arguments> 모든_화면() {
        return Stream.of(
                Arguments.of("home", "latest"),
                Arguments.of("home", "none"),
                Arguments.of("archive-list", "list"),
                Arguments.of("archive-list", "empty"),
                Arguments.of("archive-detail", "full"),
                Arguments.of("archive-detail", "preview"),
                Arguments.of("archive-detail", "small"),
                Arguments.of("repo", "repo"),
                Arguments.of("repo", "repo-no-description"),
                Arguments.of("repo", "repo-no-image"),
                Arguments.of("repo", "repo-short-only"),
                Arguments.of("repo", "repo-rewritten"));
    }

    /** digest를 그리는 화면: W9의 digest 시나리오. W1은 FE-011(DEC-32)부터 digest를 그리지 않는다. */
    static Stream<Arguments> digest_화면() {
        return Stream.of(
                Arguments.of("archive-detail", "full", "full"),
                Arguments.of("archive-detail", "small", "small"),
                Arguments.of("archive-detail", "preview", "preview"));
    }

    // ── 탑10 한 목록 ─────────────────────────────────────────

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("digest_화면")
    void 레포가_오늘의_탑10_섹션_하나에_순위순으로_나오고_짧은_소개는_그_자리에_한_줄이다(String page, String scenario, String digestScenario)
            throws Exception {
        String html = render(page, scenario);
        DigestView digest = samples.digest(digestScenario);

        assertThat(count(html, "오늘의 탑10")).isEqualTo(1);
        assertThat(html).contains("오늘 주운 레포 " + digest.totalCount() + "개", digest.dateLabel());

        // 화면에 나온 카드·한 줄의 순서와 종류
        Matcher m = Pattern.compile("<li class=\"rank-item rank-item--(full|short)\" id=\"([^\"]+)\"")
                .matcher(html);
        List<String> ids = new ArrayList<>();
        List<String> kinds = new ArrayList<>();
        while (m.find()) {
            ids.add(m.group(2));
            kinds.add(m.group(1));
        }
        assertThat(ids)
                .containsExactlyElementsOf(
                        digest.top10().stream().map(RepoCardView::anchorId).toList());
        assertThat(kinds)
                .containsExactlyElementsOf(digest.top10().stream()
                        .map(c -> c.kind() == CardKind.FULL ? "full" : "short")
                        .toList());
        assertThat(kinds).contains("full", "short"); // 카드와 한 줄이 섞여 있다

        // 짧은 소개 한 줄: 순위 · 이름(GitHub 링크) · ★ 오늘 · 총. 소개 글·카드 링크는 없다.
        for (RepoCardView c : digest.top10()) {
            String block = cardBlock(html, c.anchorId());
            assertThat(rankChipText(block)).isEqualTo(c.rankLabel());
            assertThat(block)
                    .contains("href=\"" + c.githubUrl() + "\"", "★ 오늘 " + c.todayStars() + " · 총 " + c.totalStars());
            if (c.kind() == CardKind.SHORT) {
                assertThat(block).doesNotContain("왜 주목받나요?", "쉽게 말하면", "<details", "지난 소개");
            } else {
                assertThat(block).contains("href=\"" + c.repoPageUrl() + "\"", "이 레포의 지난 소개 →");
            }
        }
    }

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("digest_화면")
    void 유형_배지와_없어진_섹션과_연속_탑10_문구가_없다(String page, String scenario, String ignored) throws Exception {
        String html = render(page, scenario);
        assertThat(html)
                .doesNotContain(
                        "새로 등장한 레포",
                        "계속 머무는 레포",
                        "아직 분석하지 못한",
                        "연속 탑10",
                        "오늘 처음 탑10",
                        "신규",
                        "재등장",
                        "첫 등장",
                        "다시 등장",
                        "badge");
        // "탑10"은 섹션 제목에만 (배지 "탑10" 없음)
        assertThat(count(html, "탑10")).isEqualTo(1);
    }

    @Test
    void 템플릿이_삭제된_DTO_필드와_미리보기_여부를_쓰지_않는다() {
        for (String t : TEMPLATES) {
            String src = read(t);
            assertThat(src)
                    .as(t)
                    .doesNotContain(
                            "badges",
                            "countSummary",
                            "newRepos",
                            "streakLabel",
                            "releaseLabel",
                            "changeSummary",
                            "top10Count",
                            "newCount",
                            "stayingCount",
                            "unanalyzed",
                            "staying",
                            ".preview}",
                            "digest.preview");
        }
    }

    // ── 순위 변화·reason·미리보기 띠 ─────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {"full", "small"})
    void rankChange가_null인_카드에는_순위_변화_표기가_없다(String scenario) throws Exception {
        String html = render("archive-detail", scenario);
        List<RepoCardView> cards = samples.digest(scenario).top10();
        assertThat(cards).anyMatch(c -> c.rankChange() == null);
        for (RepoCardView c : cards) {
            String block = cardBlock(html, c.anchorId());
            if (c.rankChange() == null) {
                assertThat(block).doesNotContain("rank-change", "▲", "▼", "–", "()");
            } else {
                assertThat(block).contains(">" + c.rankChange() + "</span>");
            }
        }
    }

    @Test
    void reason이_null인_카드는_왜_주목받나요와_근거가_없다() throws Exception {
        String html = render("archive-detail", "full");
        List<RepoCardView> full = samples.digestFull().top10().stream()
                .filter(c -> c.kind() == CardKind.FULL)
                .toList();
        assertThat(full).anyMatch(c -> c.reason() == null);
        for (RepoCardView c : full) {
            String block = cardBlock(html, c.anchorId());
            if (c.reason() == null) {
                assertThat(block).doesNotContain("왜 주목받나요?", "근거:");
            } else {
                assertThat(block).contains("왜 주목받나요?", c.reason(), "근거: " + c.evidenceText());
            }
        }
    }

    @Test
    void 웹_전용_필드가_나오고_자세한_분석은_접혀_있다() throws Exception {
        String html = render("archive-detail", "full");
        RepoCardView first = samples.digestFull().top10().getFirst();
        String block = cardBlock(html, first.anchorId());
        assertThat(block).contains(first.hook(), first.oneLiner(), "쉽게 말하면", first.easyExplanation(), first.ageLabel());
        assertThat(block).contains("<summary>자세한 분석 펼치기</summary>");
        assertThat(Jsoup.parseBodyFragment(block).select("details.intro-detail nav.detail-toc"))
                .hasSize(1);
        RepoCardView prose = samples.digestSmall().newRepos().getFirst();
        assertThat(prose.detail()).isNotNull();
        assertThat(cardBlock(render("archive-detail", "small"), prose.anchorId()))
                .contains("<summary>자세한 분석 펼치기</summary>");
        assertThat(html).containsPattern("<details class=\"intro-detail\">");
        assertThat(html).doesNotContain("<details open", "open=\"open\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"preview", "full"})
    void 웹에는_미리보기_띠가_없다(String scenario) throws Exception {
        assertThat(render("archive-detail", scenario)).doesNotContain("미리보기 메일", "발송되지 않았어요");
        assertThat(render("home", "latest")).doesNotContain("미리보기 메일", "발송되지 않았어요");
    }

    // ── 앵커·AI 글 출력 ─────────────────────────────────────

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("digest_화면")
    void 모든_카드에_owner__name_앵커가_있다(String page, String scenario, String digestScenario) throws Exception {
        String html = render(page, scenario);
        for (RepoCardView c : samples.digest(digestScenario).top10()) {
            assertThat(c.anchorId()).isEqualTo(c.fullName().replace("/", "--"));
            assertThat(count(html, "id=\"" + c.anchorId() + "\""))
                    .as(c.anchorId())
                    .isEqualTo(1);
        }
    }

    @Test
    void 템플릿에_th_utext가_없다() {
        for (String t : TEMPLATES) {
            assertThat(read(t)).as(t).doesNotContain("th:utext", "[(${card", "[(${repo", "[(${digest", "[(${item");
        }
    }

    @Test
    void AI_글은_HTML이_이스케이프되어_나온다() throws Exception {
        String html = render("archive-detail", "xss");
        assertThat(html).doesNotContain("<script>alert", "<b>굵게</b>");
        String escaped = "&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;&lt;b&gt;굵게&lt;/b&gt;";
        for (String field : List.of("hook", "oneLiner", "easy", "reason", "evidence", "detail")) {
            assertThat(html).as(field).contains(field + " " + escaped);
        }
    }

    // ── 빈 상태 ────────────────────────────────────────────

    @Test
    void W1_none은_최근_메일_미리보기_없이_서비스_소개와_구독_폼이다() throws Exception {
        String html = render("home", "none");
        assertThat(html).contains("이렇게 받아요", "자주 묻는 질문", "subscribe-form");
        assertThat(html).doesNotContain("최근 메일 미리보기", "mail-frame", "오늘의 탑10", "지난 메일 모아 보기");
    }

    @Test
    void W1_latest는_구독_폼과_최근_메일_미리보기와_그날_전체_보기_링크가_있다() throws Exception {
        String html = render("home", "latest");
        DigestView digest = samples.digestFull();
        assertThat(html)
                .contains(
                        "subscribe-form",
                        "action=\"/subscribe\"",
                        "최근 메일 미리보기",
                        "href=\"" + digest.pageUrl() + "\">" + digest.dateLabel() + " 메일 전체 보기 →</a>");
        assertThat(html).doesNotContain("오늘의 탑10", "첫 메일이 나가면");
        assertThat(html).doesNotContain("이메일 주소 형식을 확인해 주세요.", "동의가 필요해요."); // errors 없음
    }

    @Test
    void W8_empty는_빈_상태_문구와_구독_버튼이다() throws Exception {
        String html = render("archive-list", "empty");
        assertThat(html)
                .contains("아직 보낸 메일이 없어요. 첫 메일이 나가면 여기에 모아 둘게요.", "<a class=\"button\" href=\"/subscribe\">구독하기</a>");
    }

    @Test
    void W8_list는_날짜별_한_줄이_최신순이다() throws Exception {
        String html = render("archive-list", "list");
        int prev = -1;
        for (var item : archives.archiveList().items()) {
            int at = html.indexOf("<a class=\"tnum\" href=\"" + item.url() + "\">" + item.dateLabel() + "</a>");
            assertThat(at).as(item.dateLabel()).isGreaterThan(prev);
            prev = at;
            assertThat(html).contains(item.headline(), "레포 " + item.totalCount() + "개");
        }
        assertThat(html).doesNotContain("아직 보낸 메일이 없어요");
    }

    @Test
    void W1_짧은_구독_폼도_브라우저_검사로_이메일_형식과_동의를_요구한다() throws Exception {
        Element form = Jsoup.parse(render("home", "latest")).selectFirst("form.subscribe-form");
        assertThat(form).isNotNull();
        assertThat(form.attr("action")).isEqualTo("/subscribe");
        assertThat(form.select("input[type=email][name=email][required]")).hasSize(1);
        assertThat(form.select("input[type=checkbox][name=consent][value=true][required]"))
                .hasSize(1);
    }

    @Test
    void W8_list는_모든_날짜를_한_페이지에_보이고_페이지_나눔과_미리보기_표시가_없다() throws Exception {
        Document html = Jsoup.parse(render("archive-list", "list"));
        List<String> links = html.select("main a[href^=/archive/]").eachAttr("href");
        assertThat(links)
                .containsExactlyElementsOf(archives.archiveList().items().stream()
                        .map(item -> item.url())
                        .toList());
        assertThat(html.select("a[href*=page=], a[rel=next], a[rel=prev], nav.pagination"))
                .isEmpty();
        assertThat(html.select("main").text()).doesNotContain("미리보기", "다음 페이지", "이전 페이지");
    }

    @Test
    void W10_short_only는_빈_상태_문구와_소개_기록만_보여준다() throws Exception {
        String html = render("repo", "repo-short-only");
        var repo = repoPages.repoPage("repo-short-only");
        assertThat(html).contains("깃줍 소개 기록", repo.fullName(), "href=\"" + repo.githubUrl() + "\"", "GitHub에서 보기 ↗");
        assertThat(html).doesNotContain("아직 자세히 소개한 적이 없어요");
        assertThat(html).doesNotContain("가장 최근 자세한 분석", "왜 주목받나요?");
        for (var l : repo.log()) {
            assertThat(html)
                    .contains("<span class=\"intro-log__date\">" + l.dateLabel() + "</span>")
                    .contains("<a class=\"intro-log__day\" href=\"" + l.dayUrl() + "\">그날 소개 →</a>");
        }
        assertThat(html).contains("짧은 소개만 보낸 날");
    }

    @Test
    void W10_repo는_가장_최근_자세한_분석과_소개_기록이_최신순이다() throws Exception {
        String html = render("repo", "repo");
        var repo = repoPages.repoPage("repo");
        RepoCardView intro = repo.latestDetail().card();
        assertThat(Jsoup.parse(html).select("h2.section__title").eachText())
                .contains("가장 최근 자세한 분석 · " + repo.latestDetail().headingNote());
        assertThat(Jsoup.parse(html)
                        .select("h2.section__title > span.section__note")
                        .eachText())
                .containsExactly(repo.latestDetail().headingNote());
        assertThat(html).contains(repo.summary());
        assertThat(Jsoup.parse(html).getElementById(intro.anchorId()).text())
                .doesNotContain(
                        intro.hook(),
                        intro.oneLiner(),
                        intro.easyExplanation(),
                        "왜 주목받나요?",
                        intro.reason(),
                        "근거: " + intro.evidenceText());
        Element detail = Jsoup.parse(html).getElementById(intro.anchorId()).selectFirst("details.intro-detail");
        assertThat(detail.child(0).outerHtml())
                .isEqualTo(
                        "<summary>그날 쓴 분석 펼치기 <span class=\"intro-detail__note\">그날 기준이라 지금과 다를 수 있어요</span></summary>");
        assertThat(detail.select("nav.detail-toc")).hasSize(1);
        assertThat(detail.select("section.detail-section > h4").eachText())
                .containsExactlyElementsOf(intro.detailView().sections().stream()
                        .map(s -> s.number() + ". " + s.heading())
                        .toList())
                .first()
                .asString()
                .startsWith("1. ");
        assertThat(html).doesNotContain("아직 자세히 소개한 적이 없어요");
        int prev = -1;
        for (var l : repo.log()) {
            int at = html.indexOf("<span class=\"intro-log__date\">" + l.dateLabel() + "</span>");
            assertThat(at).as(l.dateLabel()).isGreaterThan(prev);
            prev = at;
        }
        assertThat(html).contains("짧은 소개만 보낸 날");
    }

    @Test
    void 소개_행이_없는_날은_섹션_대신_빈_날_문구다() throws Exception {
        String html = render("archive-detail", "no-rows");
        assertThat(html).contains("오늘은 주울 게 없었어요", "오늘 주운 레포 0개");
        assertThat(html).doesNotContain("오늘의 탑10");
    }

    // ── 공통 머리·꼬리, lang, meta ──────────────────────────

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("모든_화면")
    void 공통_머리_꼬리가_있고_꼬리말에_개인정보_처리방침_링크가_있다(String page, String scenario) throws Exception {
        String html = render(page, scenario);
        assertThat(count(html, "<header class=\"site-header\">")).isEqualTo(1);
        assertThat(count(html, "<footer class=\"site-footer\">")).isEqualTo(1);
        String footer = html.substring(html.indexOf("<footer class=\"site-footer\">"), html.indexOf("</footer>"));
        assertThat(footer).contains("<a href=\"/privacy\">개인정보 처리방침</a>", "<a href=\"/subscribe\">구독하기</a>");
        assertThat(html)
                .doesNotContain("th:fragment", "th:block", "<th:", "th:remove", "[#", "[("); // 조각 정의가 그대로 새지 않는다
    }

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("모든_화면")
    void lang_ko이고_title과_description이_모델_meta_값이며_noindex가_없다(String page, String scenario) throws Exception {
        String html = render(page, scenario);
        PageMeta meta = ArchivePageProbeController.meta(page);
        assertThat(html).startsWith("<!DOCTYPE html>").contains("<html lang=\"ko\">");
        assertThat(count(html, "<title>")).isEqualTo(1);
        assertThat(html)
                .contains(
                        "<title>" + meta.title() + "</title>",
                        "<meta name=\"description\" content=\"" + meta.description() + "\">");
        assertThat(html).doesNotContain("noindex", "name=\"robots\"");
    }

    // ── digest 조각 자리 (gitjoop-docs#63) ───────────────────

    @Test
    void digest_조각은_W9가_h1로_날짜를_쓰고_W1은_digest를_그리지_않는다() throws Exception {
        // FE-011(DEC-32): W1은 digest 조각 대신 latest 메일 모양 틀을 그린다
        String detail = render("archive-detail", "full");
        String home = render("home", "latest");
        Element detailCards = digestCards(detail);
        assertThat(detailCards.select("li.rank-item"))
                .hasSize(samples.digestFull().top10().size());
        String date = samples.digestFull().dateLabel();
        assertThat(detail).contains("<h1 class=\"tnum\">" + date + "</h1>");
        assertThat(Jsoup.parse(home).select("section.digest, li.rank-item")).isEmpty();
    }

    // ── 도우미 ────────────────────────────────────────────

    /** {@code section.digest} 안 "오늘의 탑10" 카드 목록 섹션. */
    static Element digestCards(String html) {
        Elements sections = Jsoup.parse(html).select("section.digest > section.section");
        assertThat(sections).hasSize(1);
        return sections.first();
    }

    static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
            n++;
        }
        return n;
    }

    /**
     * id="anchorId"인 카드·한 줄의 HTML: 그 위치부터 그 {@code <li>}가 닫힐 때까지. 자세한 분석(FE-007) 안의 {@code <li>}·{@code
     * </ol>}·{@code </section>}에서 끊기지 않게 {@code <li>} 깊이를 센다.
     */
    static String cardBlock(String html, String anchorId) {
        int start = html.indexOf("id=\"" + anchorId + "\"");
        assertThat(start).as(anchorId).isNotNegative();
        Matcher tag = Pattern.compile("<li[\\s>]|</li>").matcher(html);
        int depth = 1;
        int end = html.length();
        int from = start;
        while (tag.find(from)) {
            depth += tag.group().startsWith("</") ? -1 : 1;
            if (depth == 0) {
                end = tag.start();
                break;
            }
            from = tag.end();
        }
        return html.substring(start, end);
    }

    /** 카드·한 줄 블록 첫 순위 칩의 글자(숫자 + 위). */
    static String rankChipText(String block) {
        Element chip = Jsoup.parseBodyFragment(block).selectFirst("span.rank-chip");
        assertThat(chip).as("순위 칩").isNotNull();
        return chip.text().replace(" ", "");
    }

    /** 주석(<!--/* ... *&#47;-->, <!-- -->)을 뺀 템플릿 소스. */
    static String read(String template) {
        try {
            return Files.readString(PAGES.resolve(template + ".html")).replaceAll("(?s)<!--.*?-->", "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
