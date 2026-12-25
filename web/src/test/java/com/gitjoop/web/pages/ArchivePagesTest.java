package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.StayLineView;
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

    List<ArchiveItemView> days() {
        return archives.archiveList().months().stream()
                .flatMap(month -> month.items().stream())
                .toList();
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
                Arguments.of("repo", "repo-dated"),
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

    // ── 새로 들어온 레포·계속 있는 레포 (FE-027, 04 §7.6) ─────────

    /** 화면에 그릴 줄의 순서: 새로 들어온 레포(순위순) 다음 계속 있는 레포(순위순). */
    static List<String> anchors(DigestView digest) {
        List<String> ids = new ArrayList<>(
                digest.newRepos().stream().map(RepoCardView::anchorId).toList());
        digest.stayRepos().stream().map(StayLineView::anchorId).forEach(ids::add);
        return ids;
    }

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("digest_화면")
    void 새로_들어온_레포와_계속_있는_레포가_두_구역에_순위순으로_나오고_짧은_소개는_그_자리에_한_줄이다(String page, String scenario, String digestScenario)
            throws Exception {
        String html = render(page, scenario);
        DigestView digest = samples.digest(digestScenario);

        assertThat(count(html, "새로 들어온 레포")).isEqualTo(1);
        assertThat(count(html, "계속 있는 레포")).isEqualTo(1);
        assertThat(html.indexOf("새로 들어온 레포")).isLessThan(html.indexOf("계속 있는 레포"));
        assertThat(html).contains(digest.countLabel(), digest.dateLabel());

        // 화면에 나온 카드·한 줄의 순서와 종류
        Matcher m = Pattern.compile("<li class=\"rank-item rank-item--(full|short|stay)\" id=\"([^\"]+)\"")
                .matcher(html);
        List<String> ids = new ArrayList<>();
        List<String> kinds = new ArrayList<>();
        while (m.find()) {
            ids.add(m.group(2));
            kinds.add(m.group(1));
        }
        assertThat(ids).containsExactlyElementsOf(anchors(digest));
        List<String> expectedKinds = new ArrayList<>(digest.newRepos().stream()
                .map(c -> c.kind() == CardKind.SHORT ? "short" : "full")
                .toList());
        digest.stayRepos().forEach(l -> expectedKinds.add("stay"));
        assertThat(kinds).containsExactlyElementsOf(expectedKinds);
        assertThat(kinds).contains("full", "short", "stay"); // 카드와 한 줄이 섞여 있다
        int stayAt = html.indexOf("계속 있는 레포");
        for (RepoCardView c : digest.newRepos()) {
            assertThat(html.indexOf("id=\"" + c.anchorId() + "\""))
                    .as(c.anchorId())
                    .isLessThan(stayAt);
        }

        // 짧은 소개: 순위 줄, 이름(GitHub 링크), 스타, 준비하지 못했다는 안내. 소개 글은 없다.
        for (RepoCardView c : digest.newRepos()) {
            String block = cardBlock(html, c.anchorId());
            assertThat(rankChipText(block)).isEqualTo(c.rankLabel());
            assertThat(block)
                    .contains(
                            "href=\"" + c.githubUrl() + "\"",
                            ">오늘 " + c.todayStars() + "</span>",
                            ">총 " + c.totalStars() + "</span>")
                    .doesNotContain("★", "→", "↗", "이 레포의 지난 소개");
            if (c.kind() == CardKind.SHORT) {
                assertThat(block)
                        .contains("오늘은 소개 글을 준비하지 못해 순위만 알려 드려요.")
                        .doesNotContain("왜 주목받나요?", "쉽게 설명하면", "<details");
            } else {
                assertThat(block).doesNotContain("소개 글을 준비하지 못해");
            }
        }
        // 계속 있는 레포 한 줄: 순위 · 이름(GitHub 링크) · n일째 · 순위 변화 · 릴리스. 표정·스타 없음
        for (StayLineView l : digest.stayRepos()) {
            String block = cardBlock(html, l.anchorId());
            assertThat(rankChipText(block)).isEqualTo(l.rankLabel());
            assertThat(block)
                    .contains("href=\"" + l.githubUrl() + "\"", l.dayLabel())
                    .doesNotContain("★", "<img", "쉽게 설명하면");
        }
    }

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("digest_화면")
    void 유형_배지와_없어진_섹션과_연속_탑10_문구가_없다(String page, String scenario, String digestScenario) throws Exception {
        String html = render(page, scenario);
        assertThat(html)
                .doesNotContain(
                        "오늘의 탑10",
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
        // "탑10"은 돌아온 안내(returnNote)에만 (배지 "탑10" 없음)
        long notes = samples.digest(digestScenario).newRepos().stream()
                .filter(c -> c.returnNote() != null)
                .count();
        assertThat(count(html, "탑10")).isEqualTo((int) notes);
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
                            "streakLabel",
                            "changeSummary",
                            "top10Count",
                            "top10",
                            "totalCount",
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
        List<RepoCardView> cards = samples.digest(scenario).newRepos();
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
        List<RepoCardView> full = samples.digestFull().newRepos().stream()
                .filter(c -> c.kind() != CardKind.SHORT)
                .toList();
        assertThat(full).anyMatch(c -> c.reason() == null);
        for (RepoCardView c : full) {
            String block = cardBlock(html, c.anchorId());
            String title = c.kind() == CardKind.RETURN ? "그동안 바뀐 점" : "왜 주목받나요?";
            if (c.reason() == null) {
                assertThat(block).doesNotContain("왜 주목받나요?", "그동안 바뀐 점", "근거:");
            } else {
                assertThat(block).contains(title, c.reason(), "근거: " + c.evidenceText());
            }
        }
    }

    @Test
    void 웹_전용_필드가_나오고_자세한_분석은_W10에_접혀_있다() throws Exception {
        String html = render("archive-detail", "full");
        RepoCardView first = samples.digestFull().newRepos().getFirst();
        String block = cardBlock(html, first.anchorId());
        assertThat(block)
                .contains(first.hook(), "쉽게 설명하면", first.ageLabel())
                .contains(first.easyParagraphs())
                .doesNotContain(first.oneLiner());
        String repo = render("repo", "digest-full");
        assertThat(repo).contains("자세한 분석 펼치기</span>", "자세한 분석 접기</span>");
        assertThat(Jsoup.parse(repo).select("details.intro-detail nav.detail-toc"))
                .hasSize(1);
        RepoCardView prose = samples.digestSmall().newRepos().getFirst();
        assertThat(prose.detail()).isNotNull();
        assertThat(render("repo", "digest-small")).contains("자세한 분석 펼치기</span>", "자세한 분석 접기</span>", prose.detail());
        assertThat(repo).containsPattern("<details class=\"intro-detail\" id=\"[^\"]+:detail\">");
        assertThat(repo).doesNotContain("<details open", "open=\"open\"");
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
        DigestView digest = samples.digest(digestScenario);
        for (RepoCardView c : digest.newRepos()) {
            assertThat(c.anchorId()).isEqualTo(c.fullName().replace("/", "--"));
        }
        for (StayLineView l : digest.stayRepos()) {
            assertThat(l.anchorId()).isEqualTo(l.fullName().replace("/", "--"));
        }
        for (String anchorId : anchors(digest)) {
            assertThat(count(html, "id=\"" + anchorId + "\"")).as(anchorId).isEqualTo(1);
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
        for (String field : List.of("hook", "oneLiner", "easy", "reason", "evidence")) {
            assertThat(html).as(field).contains(field + " " + escaped);
        }
        assertThat(render("repo", "xss-detail"))
                .as("자세한 분석은 W10")
                .contains("detail " + escaped)
                .doesNotContain("<script>alert", "<b>굵게</b>");
    }

    // ── 빈 상태 ────────────────────────────────────────────

    @Test
    void W1_none은_주운_레포_없이_서비스_소개와_구독_폼이다() throws Exception {
        String html = render("home", "none");
        assertThat(html).contains("매일 아침 8시,", "자주 묻는 질문", "subscribe-form");
        assertThat(html).doesNotContain("주운 레포</h2>", "이런 레포도 주웠어요", "이만큼 읽어요", "오늘의 탑10");
    }

    @Test
    void W1_latest는_구독_폼과_주운_레포_판과_날짜별_소개_링크가_있다() throws Exception {
        String html = render("home", "latest");
        DigestView digest = samples.digestFull();
        assertThat(html)
                .contains(
                        "subscribe-form",
                        "action=\"/subscribe\"",
                        "오늘 주운 레포",
                        digest.dateLabel(),
                        "<a href=\"/archive/dates\">지난 날짜 보기</a>");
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
        for (var item : days()) {
            int at = html.indexOf(
                    "<a class=\"day-row__date tnum\" href=\"" + item.url() + "\">" + item.dateLabel() + "</a>");
            assertThat(at).as(item.dateLabel()).isGreaterThan(prev);
            prev = at;
            assertThat(html).contains(item.headline(), item.countLabel());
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
                .containsExactlyElementsOf(
                        days().stream().map(item -> item.url()).toList());
        assertThat(html.select("a[href*=page=], a[rel=next], a[rel=prev], nav.pagination"))
                .isEmpty();
        assertThat(html.select("main").text()).doesNotContain("미리보기", "다음 페이지", "이전 페이지");
    }

    @Test
    void W10_short_only는_빈_상태_문구와_소개_기록만_보여준다() throws Exception {
        String html = render("repo", "repo-short-only");
        var repo = repoPages.repoPage("repo-short-only");
        assertThat(html).contains("깃줍 소개 기록", repo.fullName(), "href=\"" + repo.githubUrl() + "\"", "GitHub에서 보기");
        assertThat(html).doesNotContain("아직 자세히 소개한 적이 없어요");
        assertThat(html).doesNotContain("가장 최근 자세한 분석", "왜 주목받나요?");
        for (var l : repo.log()) {
            assertThat(html)
                    .contains("<span class=\"intro-log__date\">" + l.dateLabel() + "</span>")
                    .contains("<a class=\"intro-log__day\" href=\"" + l.dayUrl() + "\">그날 소개 보기</a>");
        }
        assertThat(html).contains("짧은 소개만 보낸 날");
    }

    @Test
    void W10_repo는_가장_최근_자세한_분석과_소개_기록이_최신순이다() throws Exception {
        String html = render("repo", "repo");
        var repo = repoPages.repoPage("repo");
        RepoCardView intro = repo.intro().card();
        Element latest = Jsoup.parse(html).getElementById(intro.anchorId());
        assertThat(latest.attr("aria-label")).isEqualTo("가장 최근 소개");
        assertThat(latest.selectFirst(".repo-latest__note").text())
                .isEqualTo(repo.intro().dayNote() + " 그날 소개 보기");
        assertThat(html).contains(repo.headline());
        assertThat(latest.text())
                .contains("왜 주목받나요?", intro.reason(), "근거: " + intro.evidenceText())
                .doesNotContain(intro.hook(), intro.oneLiner());
        assertThat(intro.easyParagraphs())
                .isNotEmpty()
                .allSatisfy(p -> assertThat(latest.text()).doesNotContain(p));
        Element detail = latest.selectFirst("details.intro-detail");
        assertThat(detail.hasAttr("open")).isFalse();
        assertThat(detail.child(0).text()).startsWith("자세한 분석 펼치기");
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
        assertThat(html).contains("오늘은 주울 게 없었어요", "오늘은 새 레포가 없어요");
        assertThat(html).doesNotContain("오늘의 탑10", "새로 들어온 레포", "계속 있는 레포");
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
        // FE-011(DEC-32): W1은 digest 조각 대신 latest 주운 레포 판을 그린다(FE-038)
        String detail = render("archive-detail", "full");
        String home = render("home", "latest");
        DigestView full = samples.digestFull();
        assertThat(Jsoup.parse(detail).select("section.digest li.rank-item"))
                .hasSize(full.newRepos().size() + full.stayRepos().size());
        String date = samples.digestFull().dateLabel();
        assertThat(detail).contains("<h1 class=\"tnum\">" + date + "</h1>");
        assertThat(Jsoup.parse(home).select("section.digest, li.rank-item")).isEmpty();
    }

    // ── 도우미 ────────────────────────────────────────────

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
