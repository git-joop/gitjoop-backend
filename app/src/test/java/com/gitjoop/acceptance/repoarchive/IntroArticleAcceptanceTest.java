package com.gitjoop.acceptance.repoarchive;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.detail.GitHubRelease;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.describe.DescriptionCategory;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-036·TE-038: DEC-51 구성의 소개 글이 레포 상세(W10)에 보이는 순서와, DEC-51 전에 저장된 글(F-013, F-040, F-041, F-012, F-038,
 * 02-architecture.md §6.6 ④, 04-ui-design.md §7.6·§7.7).
 *
 * <p>새 글은 {@link MultiDayRunner}가 실제 하루 배치로, 예전 글은 저장돼 있던 모양 그대로 DB에 만든다.
 */
@DisplayName("F-013·F-041 레포 상세의 소개 글")
class IntroArticleAcceptanceTest extends RepoArchiveAcceptanceSupport {

    // ── 새 글 ──────────────────────────────────────────────────

    private static final LocalDate DAY = LocalDate.of(2026, 12, 25);
    private static final String REPO = "article/new";

    private static final String EASY_1 = "리뷰를 부탁할 사람이 없을 때 써요.";
    private static final String EASY_2 = "바뀐 줄만 골라 읽고 고칠 점을 알려 줘요.";
    private static final String REASON = "검사할 파일을 정해진 로직이 골라요.";

    /** 다섯 가지 블록이 모두 있고, 화면이 종류별로 모으면 순서가 달라지게 섞은 응답. */
    private static final String ANALYSIS = """
            {"hook":"코드를 대신 검사해 줘요","label":"코드 검사 도구","oneLiner":"코드를 검사하는 도구예요.",
             "easyExplanation":"%s\\n\\n%s","reason":"%s",
             "detail":{
              "overview":["개요 문단이에요."],
              "sections":[
               {"title":"바뀐 줄만 봐요","blocks":[
                {"type":"code","text":"$ review --staged\\n  ok"},
                {"type":"paragraph","text":"예시 뒤 문단이에요."},
                {"type":"columns","style":"compare","caption":"둘을 견줘요","result":"결과 줄이에요",
                 "columns":[{"name":"전","lines":["모두 읽어요"]},{"name":"후","lines":["바뀐 줄만 읽어요"]}]},
                {"type":"list","items":["목록 하나","목록 둘"]},
                {"type":"flow","steps":[{"name":"고르기","description":"파일을 골라요"},{"name":"읽기","description":"줄을 읽어요"}]},
                {"type":"paragraph","text":"맨 뒤 문단이에요."}]},
               {"title":"편집기와 이어져요","blocks":[
                {"type":"columns","style":"link","caption":"","result":"",
                 "columns":[{"name":"편집기","lines":["부탁해요"]},{"name":"검사기","lines":["답해요"]}]},
                {"type":"paragraph","text":"연결 그림 뒤 문단이에요."}]}],
              "extras":["작은 기능이에요"],
              "recentChanges":[{"version":"v2.0.0","date":"2026-12-23","items":["설정이 줄었어요"]}],
              "who":[],"notes":["API 키가 필요해요"]}}
            """.formatted(EASY_1, EASY_2, REASON);

    private static final String WHO = "혼자 일하는 개발자가 올리기 전에 볼 때 맞아요.";

    /** {@code who}가 있는 응답. {@code notes}는 JSON 배열의 안쪽 글자. */
    private static String withWho(String notes) {
        return """
                {"hook":"코드를 대신 검사해 줘요","label":"코드 검사 도구","oneLiner":"코드를 검사하는 도구예요.",
                 "easyExplanation":"%s","reason":"%s",
                 "detail":{"overview":["개요 문단이에요."],
                  "sections":[{"title":"바뀐 줄만 봐요","blocks":[{"type":"paragraph","text":"기능 문단이에요."}]}],
                  "extras":[],"recentChanges":[],"who":["%s"],"notes":[%s]}}
                """.formatted(EASY_1, REASON, WHO, notes);
    }

    // ── DEC-51 전에 저장된 글 ─────────────────────────────────────

    private static final LocalDate OLD_DAY_1 = LocalDate.of(2026, 12, 10);
    private static final LocalDate OLD_DAY_2 = LocalDate.of(2026, 12, 24);
    /** 소제목 형식({@code version 1})으로 저장된 레포. */
    private static final String SECTIONS = "stored/sections";
    /** {@code detail_doc}이 없거나({@link #OLD_DAY_1}) 깨진({@link #OLD_DAY_2}) 레포. */
    private static final String NO_DETAIL = "stored/no-detail";

    private static final String OLD_EASY_1 = "예전 쉬운 설명 첫 문단이에요.";
    private static final String OLD_EASY_2 = "예전 쉬운 설명 둘째 문단이에요.";

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    @Test
    @DisplayName(
            "F-013, F-041, DEC-51: W10은 쉽게 설명하면 첫 문단 → 왜 주목받나요?(근거 줄 없음) → 자세한 분석 → 쓴 날 안내 순서이고 접히지 않으며, 블록은 AI가 보낸 순서다")
    void articleIsShownUnfoldedInOrder() throws Exception {
        runNewDay();
        llm.reset();
        givenDescription(REPO, Description.of("코드 검사 도구예요.", DescriptionCategory.DEV_TOOLS));
        clock.set(DAY, LocalTime.of(8, 30));
        assertThat(describeJob(DAY).run().orElseThrow().created()).isEqualTo(1);

        Page page = open("/repos/" + REPO);

        assertThat(page.status()).isEqualTo(200);
        Element about = page.doc().selectFirst(".repo-body__about");
        assertThat(about).isNotNull();
        assertThat(about.children().stream().map(IntroArticleAcceptanceTest::titleOf))
                .as("소개 글뿐이고 레포 설명은 없다")
                .containsExactly("소개 글");
        assertThat(adminVersions(REPO)).as("레포 설명이 있는 레포").containsExactly(VersionRow.first("12/25"));
        Element article = articleOf(page);
        assertThat(article.children().eachAttr("class"))
                .as("소개 글의 순서")
                .containsExactly("intro-easy", "intro-reason", "detail-body", "repo-intro__note small muted");
        assertThat(article.select(".intro-easy > *").eachText()).containsExactly("쉽게 설명하면", EASY_1);
        assertThat(article.select(".intro-reason > *").eachText())
                .as("이유만 있고 근거 줄이 없다")
                .containsExactly("왜 주목받나요?", REASON);
        assertThat(article.select(".repo-intro__note").text()).isEqualTo("12월 25일에 쓴 글이에요. 그날 소개 보기");
        assertThat(page.doc().select("main details")).as("접는 요소").isEmpty();
        assertThat(page.mainText()).doesNotContain(EASY_2, "근거:", "펼치기", "접기");
        assertThat(blocksOf(article))
                .containsExactly(
                        "h3 어떤 프로젝트인가요",
                        "p 개요 문단이에요.",
                        "h3 바뀐 줄만 봐요",
                        "pre.detail-code $ review --staged\n  ok",
                        "p 예시 뒤 문단이에요.",
                        "figure.detail-columns 둘을 견줘요 전모두 읽어요 후바뀐 줄만 읽어요 결과 줄이에요",
                        "ul.detail-list 목록 하나 목록 둘",
                        "figure.detail-flow 1 고르기 파일을 골라요 2 읽기 줄을 읽어요",
                        "p 맨 뒤 문단이에요.",
                        "h3 편집기와 이어져요",
                        "figure.detail-columns.detail-columns--linked 편집기부탁해요 검사기답해요",
                        "p 연결 그림 뒤 문단이에요.",
                        "h3 이런 것도 돼요",
                        "ul.detail-list 작은 기능이에요",
                        "h3 최근에 바뀐 점",
                        "p.detail-release v2.0.0 (12/23)",
                        "ul.detail-list 설정이 줄었어요",
                        "h3 알아 둘 점",
                        "ul.detail-list API 키가 필요해요");
    }

    @Test
    @DisplayName("F-012, DEC-51: 레포 상세가 첫 문단만 보여 주는 같은 글도 W9의 쉬운 설명은 두 문단이 모두 보이고 근거 줄은 없다")
    void dayPageKeepsBothEasyParagraphs() throws Exception {
        runNewDay();

        assertThat(articleOf(open("/repos/" + REPO)).select(".intro-easy p").eachText())
                .as("대조군: W10")
                .containsExactly(EASY_1);
        Element item = dayItem(DAY, REPO);
        assertThat(item.select(".intro-easy p").eachText()).containsExactly(EASY_1, EASY_2);
        assertThat(item.select(".intro-reason p").eachText()).containsExactly(REASON);
    }

    @Test
    @DisplayName("F-040, DEC-52: who는 W10에서 '누구에게 맞나요' 소제목으로 '알아 둘 점' 바로 앞에 한 번만 보이고, notes만 비어도 '알아 둘 점' 없이 전체 소개다")
    void whoIsShownOnceRightBeforeNotes() throws Exception {
        String withoutNotes = "article/plain";
        days.prepare(list(top(REPO, withoutNotes)));
        llm.forPrompt(promptKey(REPO), Behavior.success(withWho("\"API 키가 필요해요\"")));
        llm.forPrompt(promptKey(withoutNotes), Behavior.success(withWho("")));
        days.run(DAY);

        Page page = open("/repos/" + REPO);
        assertThat(blocksOf(articleOf(page)))
                .containsExactly(
                        "h3 어떤 프로젝트인가요",
                        "p 개요 문단이에요.",
                        "h3 바뀐 줄만 봐요",
                        "p 기능 문단이에요.",
                        "h3 누구에게 맞나요",
                        "p " + WHO,
                        "h3 알아 둘 점",
                        "ul.detail-list API 키가 필요해요");
        assertThat(page.doc().select("main :containsOwn(누구에게 맞나요)")).as("소제목").hasSize(1);
        assertThat(page.doc().select("main :containsOwn(" + WHO + ")")).as("글").hasSize(1);

        assertThat(days.introduction(DAY, withoutNotes))
                .containsEntry("volume", "FULL")
                .containsEntry("short_reason", null);
        Page plain = open("/repos/" + withoutNotes);
        assertThat(blocksOf(articleOf(plain))).endsWith("p 기능 문단이에요.", "h3 누구에게 맞나요", "p " + WHO);
        assertThat(plain.mainText()).doesNotContain("알아 둘 점");
    }

    @Test
    @DisplayName("F-040, DEC-52: '누구에게 맞나요'가 생기기 전에 version 2로 저장된 글은 레포 설명이 있어도 W10에 그 소제목 없이 저장된 그대로 열린다")
    void storedVersion2OpensWithoutWho() throws Exception {
        long runId = publishDay(OLD_DAY_2, SECTIONS).runId();
        assertThat(jdbc.update("update introduction set detail_doc = ? where run_id = ?", """
                        {"version":2,"sections":[
                          {"title":"어떤 프로젝트인가요","blocks":[{"type":"paragraph","text":"예전 개요"}]},
                          {"title":"예전 기능","blocks":[{"type":"paragraph","text":"예전 기능 문단"}]},
                          {"title":"알아 둘 점","blocks":[{"type":"list","items":["예전 제약"]}]}]}""", runId))
                .isEqualTo(1);
        givenDescription(SECTIONS, Description.of("예전 레포예요.", DescriptionCategory.DEV_TOOLS));
        clock.set(OLD_DAY_2, LocalTime.of(8, 30));
        assertThat(describeJob(OLD_DAY_2).run().orElseThrow().created()).isEqualTo(1);

        Page page = open("/repos/" + SECTIONS);

        assertThat(blocksOf(articleOf(page)))
                .containsExactly(
                        "h3 어떤 프로젝트인가요", "p 예전 개요", "h3 예전 기능", "p 예전 기능 문단", "h3 알아 둘 점", "ul.detail-list 예전 제약");
        assertThat(page.mainText()).doesNotContain("누구에게 맞나요", "누구에게 맞는지 적은 문단");
    }

    @Test
    @DisplayName(
            "F-041, DEC-51: 전에 저장된 소제목 형식은 W10에 접히지 않고 전체 글과 근거 줄이 보이고, detail_doc이 없거나 깨진 글은 자세한 분석만 없으며, W9에도 근거 줄이 있다")
    void storedArticlesAreShownWhole() throws Exception {
        storeOldDays();

        for (LocalDate day : List.of(OLD_DAY_1, OLD_DAY_2)) {
            assertOldSections(open("/repos/" + SECTIONS + "?date=" + day), day);
            assertNoDetail(open("/repos/" + NO_DETAIL + "?date=" + day), day);
            for (String repo : List.of(SECTIONS, NO_DETAIL)) {
                assertThat(dayItem(day, repo).select(".intro-reason p").eachText())
                        .as("%s %s W9", day, repo)
                        .containsExactly(reasonOf(repo, day), "근거: README 업데이트");
            }
        }
        assertOldSections(open("/repos/" + SECTIONS), OLD_DAY_2);
        assertNoDetail(open("/repos/" + NO_DETAIL), OLD_DAY_2);
    }

    @Test
    @DisplayName("F-040, F-038, DEC-51: 전에 저장된 글은 그날 배치를 다시 돌리거나 다음 날 배치를 돌려도 그대로이고, 다시 분석한 날만 새 구성이 된다")
    void onlyTheReanalyzedDayBecomesNewFormat() throws Exception {
        storeOldDays();
        List<Map<String, Object>> stored = storedArticles();
        assertThat(stored).hasSize(4);

        assertThat(jdbc.update("update daily_run set status = 'COLLECTING' where run_date = ?", OLD_DAY_2))
                .isEqualTo(1);
        clock.set(OLD_DAY_2, LocalTime.of(10, 0));
        llm.defaultBehavior(Behavior.success(ANALYSIS));
        MvcResult rerun = postOnAdminPort("/admin/batch", "date", OLD_DAY_2.toString());
        assertThat(rerun.getResponse().getRedirectedUrl()).contains("notice=BATCH_STARTED");
        assertThat(days.status(OLD_DAY_2)).as("그날 배치를 끝까지 다시 돌림").isEqualTo("SENT");
        assertThat(llm.requests()).as("다시 돌린 배치의 AI 요청").isEmpty();
        assertThat(storedArticles()).as("그날 배치를 다시 돌린 뒤").isEqualTo(stored);

        List<String> top = new ArrayList<>(List.of(SECTIONS, NO_DETAIL));
        top.addAll(names("next", "n", 8));
        days.runDay(DAY, list(top));
        assertThat(days.introduction(DAY, SECTIONS)).containsEntry("entry_kind", "STAYING");
        assertThat(storedArticles()).as("다음 날 배치 뒤").isEqualTo(stored);

        llm.reset();
        llm.forPrompt(promptKey(SECTIONS), Behavior.success(ANALYSIS));
        MvcResult reanalyzed = postOnAdminPort("/admin/runs/" + OLD_DAY_2 + "/repos/" + SECTIONS + "/reanalyze");
        assertThat(reanalyzed.getResponse().getRedirectedUrl()).contains("notice=REANALYZED");

        List<Map<String, Object>> after = storedArticles();
        assertThat(after).hasSize(4);
        for (int i = 0; i < stored.size(); i++) {
            Map<String, Object> row = after.get(i);
            if (row.get("full_name").equals(SECTIONS)
                    && row.get("run_date").toString().equals(OLD_DAY_2.toString())) {
                assertThat((String) row.get("detail_doc")).startsWith("{\"version\":2,");
                assertThat(row).containsEntry("evidence_ids", "[]").containsEntry("reason", REASON);
            } else {
                assertThat(row).as("다시 분석하지 않은 글").isEqualTo(stored.get(i));
            }
        }
        Element article = articleOf(open("/repos/" + SECTIONS));
        assertThat(article.select(".intro-easy p").eachText()).containsExactly(EASY_1);
        assertThat(article.select(".intro-reason p").eachText()).containsExactly(REASON);
        assertThat(blocksOf(article)).contains("h3 바뀐 줄만 봐요", "p 맨 뒤 문단이에요.");
        assertThat(article.text()).doesNotContain("예전");
        assertOldSections(open("/repos/" + SECTIONS + "?date=" + OLD_DAY_1), OLD_DAY_1);
        assertNoDetail(open("/repos/" + NO_DETAIL), OLD_DAY_2);
    }

    // ── 준비 ───────────────────────────────────────────────────

    /** {@code repos}가 1위부터이고 나머지는 채움 레포인 탑10. */
    private static List<String> top(String... repos) {
        List<String> top = new ArrayList<>(List.of(repos));
        top.addAll(names("fill", "f", 10 - repos.length));
        return top;
    }

    /** {@link #REPO}가 이틀 전 릴리스와 함께 1위로 처음 들어온 날을 실제 하루 배치로 돌린다. */
    private void runNewDay() {
        days.prepare(list(top(REPO)));
        github.givenRepo(
                REPO,
                RepoResponse.of(REPO)
                        .withReleases(List.of(new GitHubRelease(
                                "v2.0.0",
                                "v2.0.0",
                                "설정 파일이 하나로 줄었습니다",
                                "https://github.com/" + REPO + "/releases/tag/v2.0.0",
                                Instant.parse("2026-12-23T03:00:00Z"),
                                false,
                                false))));
        llm.forPrompt(promptKey(REPO), Behavior.success(ANALYSIS));
        days.run(DAY);
        assertThat(days.introduction(DAY, REPO)).containsEntry("volume", "FULL");
    }

    /** 공개된 이틀에 {@link #SECTIONS}는 소제목 형식으로, {@link #NO_DETAIL}은 자세한 분석 없이 저장돼 있다. 둘 다 근거와 두 문단 쉬운 설명이 있다. */
    private void storeOldDays() {
        for (LocalDate day : List.of(OLD_DAY_1, OLD_DAY_2)) {
            long runId = publishDay(day, SECTIONS, NO_DETAIL).runId();
            jdbc.update(
                    "update introduction set easy_explanation = ? where run_id = ?",
                    OLD_EASY_1 + "\n\n" + OLD_EASY_2,
                    runId);
            assertThat(jdbc.update(
                            "update introduction set detail_doc = ? where run_id = ? and repo_id = ?",
                            oldDetailDoc(day),
                            runId,
                            repoId(SECTIONS)))
                    .isEqualTo(1);
            assertThat(jdbc.update(
                            "update introduction set detail_doc = ? where run_id = ? and repo_id = ?",
                            day.equals(OLD_DAY_1) ? null : "{\"version\":1,\"sections\":[",
                            runId,
                            repoId(NO_DETAIL)))
                    .isEqualTo(1);
        }
    }

    /** 지금 코드가 쓰는 JSON과 띄어쓰기가 달라, 읽어서 다시 저장하면 글자가 달라진다. */
    private static String oldDetailDoc(LocalDate day) {
        return """
                {"version": 1, "sections": [
                  {"title": "어떤 프로젝트인가요", "paragraphs": ["예전 개요 %1$s", "예전 개요 둘째"], "flow": null},
                  {"title": "예전 기능", "paragraphs": ["예전 기능 문단"],
                   "flow": [{"name": "설치", "description": "받아요"}, {"name": "실행", "description": "켜요"}]},
                  {"title": "알아 둘 점", "paragraphs": ["예전 제약"], "flow": null}]}""".formatted(day);
    }

    private static String reasonOf(String repo, LocalDate day) {
        return repo + " 주목받는 이유 " + day;
    }

    /** 이틀의 저장된 소개 글 전부 (글자 그대로). */
    private List<Map<String, Object>> storedArticles() {
        return jdbc.queryForList("""
                select d.run_date, r.full_name, i.volume, i.final_volume, i.analysis_status, i.hook, i.label, i.one_liner,
                       i.easy_explanation, i.reason, i.evidence_ids, i.detail_doc, i.analyzed_at
                from introduction i
                join daily_run d on d.id = i.run_id
                join repository r on r.id = i.repo_id
                where d.run_date in (?, ?)
                order by d.run_date, i.rank
                """, OLD_DAY_1, OLD_DAY_2);
    }

    // ── 화면 ───────────────────────────────────────────────────

    private void assertOldSections(Page page, LocalDate day) {
        Element article = oldArticleOf(page, SECTIONS, day);
        assertThat(article.select("> .detail-body")).as("자세한 분석").hasSize(1);
        assertThat(blocksOf(article))
                .as("%s 소제목 형식", day)
                .containsExactly(
                        "h3 어떤 프로젝트인가요",
                        "p 예전 개요 " + day,
                        "p 예전 개요 둘째",
                        "h3 예전 기능",
                        "p 예전 기능 문단",
                        "figure.detail-flow 1 설치 받아요 2 실행 켜요",
                        "h3 알아 둘 점",
                        "p 예전 제약");
    }

    private static void assertNoDetail(Page page, LocalDate day) {
        Element article = oldArticleOf(page, NO_DETAIL, day);
        assertThat(article.select(".detail-body, .detail-section"))
                .as("%s 자세한 분석", day)
                .isEmpty();
    }

    /** 예전 글의 공통 모양: 쉬운 설명 두 문단, 근거 줄, 접히지 않음. */
    private static Element oldArticleOf(Page page, String repo, LocalDate day) {
        Element article = introOf(page);
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(article.select(".intro-easy p").eachText())
                .as("%s %s 쉬운 설명 전체", repo, day)
                .containsExactly(OLD_EASY_1, OLD_EASY_2);
        soft.assertThat(article.select(".intro-reason p").eachText())
                .as("%s %s 이유와 근거", repo, day)
                .containsExactly(reasonOf(repo, day), "근거: README 업데이트");
        soft.assertThat(article.select("details, nav, [id]"))
                .as("%s %s 펼치기·목차·앵커", repo, day)
                .isEmpty();
        soft.assertThat(article.closest("details")).isNull();
        soft.assertThat(page.mainText()).doesNotContain("펼치기", "접기", "목차");
        soft.assertAll();
        return article;
    }

    private static Element articleOf(Page page) {
        Element article = introOf(page);
        assertThat(article.select("> .detail-body")).as("자세한 분석").hasSize(1);
        return article;
    }

    private static Element introOf(Page page) {
        assertThat(page.status()).isEqualTo(200);
        List<Element> articles = page.doc().select("section.repo-intro");
        assertThat(articles).as("소개 글").hasSize(1);
        return articles.getFirst();
    }

    private Element dayItem(LocalDate day, String repo) throws Exception {
        Page page = open("/archive/" + day);
        assertThat(page.status()).isEqualTo(200);
        Element item = page.doc().getElementById(repo.replace("/", "--"));
        assertThat(item).as("%s W9의 %s", day, repo).isNotNull();
        return item;
    }

    private static String titleOf(Element section) {
        String label = section.attr("aria-label");
        return label.isEmpty() ? section.select("> h2").text() : label;
    }

    /** 자세한 분석의 소제목과 블록: {@code 태그.클래스 글}, 화면에 나온 순서대로. */
    private static List<String> blocksOf(Element article) {
        return article.select("> .detail-body > .detail-section > *").stream()
                .map(e -> e.tagName()
                        + e.classNames().stream().map(c -> "." + c).reduce("", String::concat)
                        + " "
                        + (e.tagName().equals("pre") ? e.wholeText() : e.text()))
                .toList();
    }
}
