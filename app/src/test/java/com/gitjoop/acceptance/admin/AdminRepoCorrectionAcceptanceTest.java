package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.describe.DescribeJob;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRunRepository;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * TE-046: 운영자가 관리 화면 A7의 폼으로 분류와 한 문장 설명을 고치는 흐름 (F-063, 02-architecture.md §4.9).
 *
 * <p>요청 주소와 이름은 테스트에 적지 않고 그려진 폼에서 읽는다: 칸은 라벨 글자로, 버튼은 버튼 글자로 찾고, 버튼의
 * {@code formaction}(없으면 폼의 {@code action})으로 폼에 있는 값을 모두 보낸다. POST를 직접 만들어 보는 확인(접속 제한, 없는 레포, HTML
 * 해석, 정기 고쳐 쓰기)은 {@code repoarchive.RepoCorrectionAcceptanceTest}(BE-153)에 있다.
 *
 * <p>날은 {@link MultiDayRunner}가 실제 하루 배치로 돌린다. 인수 테스트 앱은 {@code gitjoop.describe.since}가 비어 있어 A7의 "저장소 설명
 * 다시 만들기" 버튼이 꺼져 있으므로, 그 버튼이 부르는 {@link DescribeJob#regenerate}를 앱의 빈과 {@code since}만 바꾼 설정으로 부른다.
 */
class AdminRepoCorrectionAcceptanceTest extends AdminAcceptanceSupport {

    private static final LocalDate INTRO_DAY = LocalDate.of(2026, 12, 1);
    private static final LocalDate CORRECTED_DAY = LocalDate.of(2026, 12, 3);
    private static final LocalDate REMADE_DAY = LocalDate.of(2026, 12, 5);
    private static final LocalDate RETURN_DAY = LocalDate.of(2026, 12, 12);
    private static final LocalDate LATER_DAY = LocalDate.of(2026, 12, 14);

    private static final String REPO = "pdf/kit";
    private static final String PEER = "photo/peer";
    private static final List<String> TOP10 = Stream.concat(
                    Stream.of(REPO, PEER), MultiDayRunner.names("rest", "r", 8).stream())
            .toList();

    private static final String CATEGORY = "분류";
    private static final String SUMMARY = "한 문장 설명";
    private static final String SAVE = "저장";
    private static final String RESET = "AI 값으로 되돌리기";
    private static final String ALL_AI = "지금은 두 칸 모두 AI 값이에요.";

    private static final String AI_SUMMARY = "고슴도치 문서 도구";
    private static final String PEER_AI_SUMMARY = "너구리 사진 도구";
    private static final String TYPED = "다람쥐 자동화 도구";
    private static final String NEW_AI_SUMMARY = "두더지 보안 도구";

    @Autowired
    private DailyBatchRunner runner;

    @Autowired
    private RepoInfoRefresher repoInfoRefresher;

    @Autowired
    private RepoRepository repos;

    @Autowired
    private DailyRunRepository runs;

    @Autowired
    private RepoDetailSnapshotRepository snapshots;

    @Autowired
    private RepoDescriptionRepository descriptions;

    @Autowired
    private RepoDescriptionCallRepository calls;

    @Autowired
    private GitjoopProperties properties;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    // ── 준비 ─────────────────────────────────────────────────

    private DescribeJob describeJob() {
        GitjoopProperties p = properties;
        GitjoopProperties withSince = new GitjoopProperties(
                p.publicBaseUrl(),
                p.site(),
                p.mail(),
                p.schedule(),
                p.llm(),
                p.subscription(),
                p.bounce(),
                p.theme(),
                p.secrets(),
                new GitjoopProperties.Describe(INTRO_DAY),
                p.analyze(),
                p.send(),
                p.repoInfo());
        return new DescribeJob(
                llm,
                repoInfoRefresher,
                repos,
                runs,
                snapshots,
                descriptions,
                calls,
                withSince,
                transactionManager,
                clock);
    }

    /** 12/1 탑10이 모두 처음 소개되고 레포 설명이 생긴다: {@link #REPO}는 문서·글, {@link #PEER}는 사진·미디어, 나머지는 기타. */
    private void describedDay() {
        days.runDay(INTRO_DAY, MultiDayRunner.list(TOP10));
        llm.reset();
        givenDescription(REPO, AI_SUMMARY, DescriptionCategory.DOCS);
        givenDescription(PEER, PEER_AI_SUMMARY, DescriptionCategory.MEDIA);
        llm.defaultBehavior(Behavior.success(description("그 밖의 도구", DescriptionCategory.OTHER)));
        clock.set(INTRO_DAY, LocalTime.of(8, 30));
        assertThat(describeJob().run().orElseThrow().created()).isEqualTo(TOP10.size());
    }

    private void givenDescription(String fullName, String summary, DescriptionCategory category) {
        llm.forPrompt("## 저장소 기본 정보\n- 이름: " + fullName + "\n", Behavior.success(description(summary, category)));
    }

    private static String description(String summary, DescriptionCategory category) {
        return """
                {"summary":"%s","features":["기능 하나","기능 둘","기능 셋"],"category":"%s","what":["무엇 문단"],\
                "how":{"paragraphs":["어떻게 문단"],"flow":null},"who":["누구 문단"],"changeNote":null}""".formatted(summary, category.name());
    }

    /** 그날 그 레포의 레포 설명을 다시 만들고, 그때 AI에 넘긴 요청 하나를 돌려준다. */
    private LlmRequest remake(LocalDate day, String fullName, String summary, DescriptionCategory category) {
        llm.reset();
        givenDescription(fullName, summary, category);
        clock.set(day, LocalTime.of(10, 0));
        assertThat(describeJob().regenerate(fullName)).isEqualTo(RepoDescriptionRegenerateResult.DONE);
        assertThat(llm.requests()).as("다시 만들 때의 AI 요청").hasSize(1);
        return llm.requests().getFirst();
    }

    // ── 관리 화면의 폼 ─────────────────────────────────────────

    private static Document doc(Page page) {
        return Jsoup.parse(page.html());
    }

    private Document adminRepo(String fullName) throws Exception {
        Page page = adminGet("/admin/repos/" + fullName);
        assertThat(page.status()).isEqualTo(200);
        return doc(page);
    }

    private static FormElement form(Document page) {
        return page.expectForm("form.correction");
    }

    /** 폼에서 그 라벨이 가리키는 칸. */
    private static Element field(FormElement form, String label) {
        List<Element> labels = form.select("label").stream()
                .filter(l -> l.text().equals(label))
                .toList();
        assertThat(labels).as("라벨 %s", label).hasSize(1);
        return form.expectFirst("[id=" + labels.getFirst().attr("for") + "]");
    }

    private static void choose(FormElement form, String optionLabel) {
        Elements options = field(form, CATEGORY).select("option");
        assertThat(options.eachText()).as("고를 수 있는 분류").contains(optionLabel);
        for (Element option : options) {
            option.attr("selected", option.text().equals(optionLabel));
        }
    }

    private static void type(FormElement form, String text) {
        field(form, SUMMARY).val(text);
    }

    /** 그 글자의 버튼을 눌러 폼에 있는 값을 모두 보낸다. */
    private Page press(FormElement form, String buttonText) throws Exception {
        List<Element> buttons = form.select("button[type=submit]").stream()
                .filter(b -> b.text().equals(buttonText))
                .toList();
        assertThat(buttons).as("버튼 %s", buttonText).hasSize(1);
        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        Element button = buttons.getFirst();
        String url = button.hasAttr("formaction") ? button.attr("formaction") : form.attr("action");
        String[] params = form.formData().stream()
                .flatMap((Connection.KeyVal kv) -> Stream.of(kv.key(), kv.value()))
                .toArray(String[]::new);
        return adminPost(url, params);
    }

    /** 누른 뒤 옮겨 간 화면의 안내 글. */
    private String noticeAfter(Page pressed) throws Exception {
        return doc(follow(pressed)).expectFirst("p.notice").text();
    }

    private void correct(LocalDate day, String fullName, String category, String summary) throws Exception {
        clock.set(day, LocalTime.of(9, 0));
        FormElement form = form(adminRepo(fullName));
        choose(form, category);
        type(form, summary);
        assertThat(noticeAfter(press(form, SAVE))).isEqualTo("분류와 한 문장 설명을 저장했어요.");
    }

    /** A7 폼에 보이는 것: 채워진 두 칸, 칸 아래의 AI 값, 고친 칸과 고친 날. */
    private record FormShown(String category, String summary, String categoryHint, String summaryHint, String status) {}

    private static FormShown shownIn(Document page) {
        FormElement form = form(page);
        Element category = field(form, CATEGORY);
        Element summary = field(form, SUMMARY);
        return new FormShown(
                category.expectFirst("option[selected]").text(),
                summary.wholeText(),
                category.parent().expectFirst("p.hint").text(),
                summary.parent().expectFirst("p.hint").text(),
                form.expectFirst(".correction-status").text());
    }

    // ── 공개 화면 ─────────────────────────────────────────────

    private Document open(String path) throws Exception {
        MvcResult result = mvc.perform(MockMvcRequestBuilders.get(path).header(HttpHeaders.HOST, "localhost"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).as(path).isEqualTo(200);
        return Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** 아카이브 목록 줄(한 문장 설명·분류·분류 아이콘)과 레포 상세(분류·설명)에 쓰인 값. */
    private record PublicShown(
            String rowSummary, String rowCategory, String rowTile, String pageCategory, String pageSummary) {

        static PublicShown of(String summary, String category, String tile) {
            return new PublicShown(summary, category, tile, category, summary);
        }
    }

    private PublicShown publicShown(String fullName) throws Exception {
        Element row = open("/archive").expectFirst("a.repo-row__link[href=/repos/" + fullName + "]");
        Document page = open("/repos/" + fullName);
        return new PublicShown(
                row.expectFirst(".repo-row__summary").text(),
                row.expectFirst(".repo-row__tag").text(),
                tile(row),
                page.expectFirst(".repo-head__tag").text(),
                page.expectFirst("meta[name=description]").attr("content"));
    }

    private static String tile(Element parent) {
        return parent.expectFirst(".tile").classNames().stream()
                .filter(name -> name.startsWith("tile--"))
                .findFirst()
                .orElseThrow();
    }

    /** 아카이브에서 거르거나 찾은 레포 이름. */
    private List<String> found(String query) throws Exception {
        return open("/archive?" + query).select("a.repo-row__link").eachAttr("href").stream()
                .map(href -> href.substring("/repos/".length()))
                .toList();
    }

    private String chip(String label) throws Exception {
        return open("/archive").select("nav.chips a.chip").stream()
                .filter(c -> c.child(0).text().equals(label))
                .map(c -> c.expectFirst(".chip__count").text())
                .findFirst()
                .orElse("없음");
    }

    // ── 수용 기준 ─────────────────────────────────────────────

    @Test
    void F063_폼에서_두_칸을_고치면_아카이브와_레포_상세에_바로_쓰이고_관리_화면에_고친_칸과_날과_AI_값이_보인다() throws Exception {
        describedDay();
        assertThat(publicShown(REPO)).isEqualTo(PublicShown.of(AI_SUMMARY, "문서·글", "tile--docs"));
        assertThat(shownIn(adminRepo(REPO)))
                .isEqualTo(new FormShown("문서·글", AI_SUMMARY, "AI 값: 문서·글", "AI 값: " + AI_SUMMARY, ALL_AI));
        assertThat(chip("문서·글")).isEqualTo("1");
        assertThat(chip("사진·미디어")).isEqualTo("1");

        correct(CORRECTED_DAY, REPO, "사진·미디어", TYPED);

        assertThat(publicShown(REPO)).isEqualTo(PublicShown.of(TYPED, "사진·미디어", "tile--media"));
        assertThat(found("cat=media")).containsExactlyInAnyOrder(REPO, PEER);
        assertThat(found("cat=docs")).isEmpty();
        assertThat(chip("사진·미디어")).isEqualTo("2");
        assertThat(found("q=다람쥐")).containsExactly(REPO);
        assertThat(found("q=고슴도치")).isEmpty();
        assertThat(found("cat=media&q=다람쥐")).containsExactly(REPO);
        Element similar = open("/repos/" + PEER).expectFirst(".similar-list__link[href=/repos/" + REPO + "]");
        assertThat(tile(similar)).as("다른 레포의 비슷한 저장소에 보이는 분류 아이콘").isEqualTo("tile--media");
        assertThat(shownIn(adminRepo(REPO)))
                .isEqualTo(new FormShown(
                        "사진·미디어", TYPED, "AI 값: 문서·글", "AI 값: " + AI_SUMMARY, "운영자가 고친 값: 분류(12/3), 한 문장 설명(12/3)"));
        assertThat(publicShown(PEER))
                .as("고치지 않은 레포")
                .isEqualTo(PublicShown.of(PEER_AI_SUMMARY, "사진·미디어", "tile--media"));
    }

    @Test
    void F063_다시_만들어도_고친_값이_보이고_AI_값은_새_값이며_되돌리면_새_AI_값이_보인다() throws Exception {
        describedDay();
        correct(CORRECTED_DAY, REPO, "자동화", TYPED);

        LlmRequest sent = remake(REMADE_DAY, REPO, NEW_AI_SUMMARY, DescriptionCategory.SECURITY);

        assertThat(sent.userPrompt())
                .as("AI에 넘긴 글에는 고치기 전 AI 값만 있다")
                .contains(AI_SUMMARY, "\"DOCS\"")
                .doesNotContain("다람쥐", "AUTOMATION", "자동화");
        assertThat(publicShown(REPO)).isEqualTo(PublicShown.of(TYPED, "자동화", "tile--automation"));
        assertThat(found("cat=automation")).containsExactly(REPO);
        assertThat(found("cat=security")).isEmpty();
        assertThat(found("q=두더지")).isEmpty();
        Document corrected = adminRepo(REPO);
        assertThat(shownIn(corrected))
                .isEqualTo(new FormShown(
                        "자동화", TYPED, "AI 값: 보안·암호", "AI 값: " + NEW_AI_SUMMARY, "운영자가 고친 값: 분류(12/3), 한 문장 설명(12/3)"));

        assertThat(noticeAfter(press(form(corrected), RESET))).isEqualTo("AI 값으로 되돌렸어요.");

        assertThat(publicShown(REPO)).isEqualTo(PublicShown.of(NEW_AI_SUMMARY, "보안·암호", "tile--security"));
        assertThat(found("cat=security")).containsExactly(REPO);
        assertThat(found("q=두더지")).containsExactly(REPO);
        assertThat(found("q=다람쥐")).isEmpty();
        assertThat(shownIn(adminRepo(REPO)))
                .isEqualTo(new FormShown("보안·암호", NEW_AI_SUMMARY, "AI 값: 보안·암호", "AI 값: " + NEW_AI_SUMMARY, ALL_AI));
    }

    @Test
    void F063_한_칸만_고치고_다시_만들면_고친_칸은_그대로이고_다른_칸은_새_AI_값이다() throws Exception {
        describedDay();
        correct(CORRECTED_DAY, REPO, "자동화", AI_SUMMARY);
        correct(CORRECTED_DAY, PEER, "사진·미디어", TYPED);
        assertThat(publicShown(REPO)).isEqualTo(PublicShown.of(AI_SUMMARY, "자동화", "tile--automation"));
        assertThat(publicShown(PEER)).isEqualTo(PublicShown.of(TYPED, "사진·미디어", "tile--media"));

        LlmRequest categoryOnly = remake(REMADE_DAY, REPO, NEW_AI_SUMMARY, DescriptionCategory.SECURITY);
        LlmRequest summaryOnly = remake(REMADE_DAY, PEER, "수달 협업 도구", DescriptionCategory.COLLAB);

        assertThat(categoryOnly.userPrompt()).contains("\"DOCS\"").doesNotContain("AUTOMATION", "자동화");
        assertThat(summaryOnly.userPrompt()).contains(PEER_AI_SUMMARY).doesNotContain("다람쥐");
        assertThat(publicShown(REPO)).isEqualTo(PublicShown.of(NEW_AI_SUMMARY, "자동화", "tile--automation"));
        assertThat(publicShown(PEER)).isEqualTo(PublicShown.of(TYPED, "협업", "tile--collab"));
        assertThat(shownIn(adminRepo(REPO)))
                .isEqualTo(new FormShown(
                        "자동화", NEW_AI_SUMMARY, "AI 값: 보안·암호", "AI 값: " + NEW_AI_SUMMARY, "운영자가 고친 값: 분류(12/3)"));
        assertThat(shownIn(adminRepo(PEER)))
                .isEqualTo(new FormShown("협업", TYPED, "AI 값: 협업", "AI 값: 수달 협업 도구", "운영자가 고친 값: 한 문장 설명(12/3)"));
    }

    /** 12/12에 다시 돌아온 소개를 쓸 때의 고친 값이 저장되고, 그 뒤 또 고치거나 다시 만들거나 되돌려도 그날 글은 그대로다. */
    @Test
    void F063_이미_저장된_소개의_한_문장_설명은_또_고쳐도_바뀌지_않는다() throws Exception {
        describedDay();
        correct(CORRECTED_DAY, REPO, "자동화", TYPED);
        assertThat(oneLiner(INTRO_DAY)).as("고치기 전에 저장된 글").isEqualTo(MultiDayRunner.oneLinerOf(REPO));

        days.prepare(MultiDayRunner.list(TOP10));
        github.givenRepo(REPO, RepoResponse.of(REPO).withReadme("# " + REPO + "\n\n새 기능\n"));
        llm.reset();
        llm.forPrompt(
                MultiDayRunner.promptKey(REPO),
                Behavior.success(MultiDayRunner.returnAnalysis("새 기능을 들고 돌아왔어요", "새 기능이 생겼어요.", "readme")));
        days.run(RETURN_DAY);

        assertThat(llm.requests()).as("하루 배치의 AI 요청").hasSize(1);
        assertThat(llm.requests().getFirst().userPrompt())
                .contains(AI_SUMMARY, "\"DOCS\"")
                .doesNotContain("다람쥐", "AUTOMATION", "자동화");
        assertThat(oneLiner(RETURN_DAY)).isEqualTo(TYPED);
        assertThat(introCard()).contains(TYPED);
        assertThat(days.mailOn(RETURN_DAY).text()).contains(TYPED);
        List<Map<String, Object>> introsBefore = introductions();
        assertThat(introsBefore).hasSize(2 * TOP10.size());
        String cardBefore = introCard();

        correct(LATER_DAY, REPO, "협업", "나중에 또 고친 문장");
        assertThat(publicShown(REPO)).isEqualTo(PublicShown.of("나중에 또 고친 문장", "협업", "tile--collab"));
        assertThat(introductions()).isEqualTo(introsBefore);
        remake(LATER_DAY, REPO, NEW_AI_SUMMARY, DescriptionCategory.SECURITY);
        press(form(adminRepo(REPO)), RESET);
        assertThat(publicShown(REPO)).isEqualTo(PublicShown.of(NEW_AI_SUMMARY, "보안·암호", "tile--security"));

        assertThat(introductions()).isEqualTo(introsBefore);
        assertThat(introCard()).isEqualTo(cardBefore);
    }

    @Test
    void F063_레포_설명이_없는_레포의_관리_화면에는_고치기_폼이_없다() throws Exception {
        days.runDay(INTRO_DAY, MultiDayRunner.list(TOP10));

        Document page = adminRepo(REPO);

        assertThat(page.expectFirst("main").text()).contains("아직 저장소 설명이 없어요.").doesNotContain("고치기", RESET);
        assertThat(page.select("form.correction, [name=category], [name=summary], [action*=correction]"))
                .isEmpty();
    }

    @Test
    void F063_201자와_빈_값은_두_칸_모두_저장되지_않고_돌아온_폼에서_고쳐_다시_보내면_저장된다() throws Exception {
        describedDay();
        correct(CORRECTED_DAY, REPO, "자동화", TYPED);
        FormShown stored = shownIn(adminRepo(REPO));
        clock.set(REMADE_DAY, LocalTime.of(9, 0));

        FormElement form = form(adminRepo(REPO));
        choose(form, "협업");
        type(form, "가".repeat(201));
        Page tooLong = press(form, SAVE);
        assertRejected(tooLong, "한 문장 설명은 200자까지 적을 수 있어요.", stored);

        FormElement returned = form(doc(tooLong));
        type(returned, "");
        Page blank = press(returned, SAVE);
        assertRejected(blank, "한 문장 설명을 적어 주세요.", stored);

        FormElement again = form(doc(blank));
        type(again, "나".repeat(200));
        assertThat(noticeAfter(press(again, SAVE))).isEqualTo("분류와 한 문장 설명을 저장했어요.");
        assertThat(publicShown(REPO)).isEqualTo(PublicShown.of("나".repeat(200), "협업", "tile--collab"));
        assertThat(shownIn(adminRepo(REPO)).status()).isEqualTo("운영자가 고친 값: 분류(12/5), 한 문장 설명(12/5)");
    }

    private void assertRejected(Page rejected, String error, FormShown stored) throws Exception {
        assertThat(rejected.status()).isEqualTo(400);
        assertThat(doc(rejected).expectFirst(".correction-error").text()).isEqualTo(error);
        assertThat(shownIn(adminRepo(REPO))).as("저장된 값은 그대로").isEqualTo(stored);
        assertThat(publicShown(REPO)).isEqualTo(PublicShown.of(TYPED, "자동화", "tile--automation"));
    }

    private String oneLiner(LocalDate day) {
        return jdbc.queryForObject(
                "select i.one_liner from introduction i join daily_run d on d.id = i.run_id"
                        + " join repository r on r.id = i.repo_id where d.run_date = ? and r.full_name = ?",
                String.class,
                day,
                REPO);
    }

    private List<Map<String, Object>> introductions() {
        return jdbc.queryForList("select * from introduction order by id");
    }

    /** 날짜별 소개(W9) 12/12의 {@link #REPO} 카드 글자. */
    private String introCard() throws Exception {
        return open("/archive/" + RETURN_DAY)
                .expectFirst("li[id=" + REPO.replace("/", "--") + "]")
                .text();
    }
}
