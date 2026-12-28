package com.gitjoop.acceptance.repoarchive;

import static com.gitjoop.acceptance.support.MultiDayRunner.hookOf;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.newCard;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-038: 기능 설명이 하나도 없는 전체 소개 응답은 짧은 소개가 된다 (F-024, F-036, F-038, DEC-54, 02-architecture.md §6.6 ③
 * "기능 설명이 없는 글"). 하루 배치부터 메일, 날짜별 상세(W9), 레포 상세(W10), 관리 화면 A2까지 이어서 본다.
 */
@DisplayName("F-024 기능 설명이 없는 전체 소개")
class NoFeatureIntroAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 25);

    /** {@code sections}가 빈 배열인 응답을 받는 레포. */
    private static final String EMPTY = "nofeature/empty";
    /** 기능 소제목에 제목만 있는 응답을 받는 레포. */
    private static final String TITLE_ONLY = "nofeature/titled";
    /** 주 모델은 거절하고 다시 요청 모델이 {@link #EMPTY}와 같은 응답을 보내는 레포. */
    private static final String REFUSED = "nofeature/refused";
    /** 같은 날 정상 응답을 받는 레포. */
    private static final String NORMAL = "feature/normal";

    private static final String HOOK = "기능을 빠뜨린 글의 제목";
    private static final String SHORT_NOTICE = "오늘은 소개 글을 준비하지 못해 순위만 알려 드려요.";
    private static final String NO_FEATURES = "기능 설명이 없음 (detail.sections)";
    private static final String REFUSED_NO_FEATURES = "claude-opus-5-5 거절(cyber) 뒤 claude-opus-4-8: " + NO_FEATURES;

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    @Test
    @DisplayName(
            "F-024, F-036, DEC-54: sections가 비거나 제목만 있으면(거절 뒤 다시 요청한 글도) 메일과 W9에 짧은 소개로 나가고, A2에 사유·실패 이유·원본 출력·비용이 보이며, AI를 더 부르지 않는다")
    void articleWithoutFeaturesIsShortEverywhere() throws Exception {
        runDay();

        assertThat(modelsAsked(EMPTY)).containsExactly(LlmRequest.Model.MAIN);
        assertThat(modelsAsked(TITLE_ONLY)).containsExactly(LlmRequest.Model.MAIN);
        assertThat(modelsAsked(REFUSED)).containsExactly(LlmRequest.Model.MAIN, LlmRequest.Model.FALLBACK);

        OutgoingMail mail = days.mailOn(DAY);
        String mailHtml = Jsoup.parse(mail.html()).text();
        Page day = open("/archive/" + DAY);
        assertThat(day.status()).isEqualTo(200);
        for (String repo : List.of(EMPTY, TITLE_ONLY, REFUSED)) {
            assertThat(newCard(mail.text(), repo).lines().skip(1).map(String::strip))
                    .as("%s 메일 텍스트: 순위 줄 아래에는 주소와 레포 상세 링크뿐", repo)
                    .containsExactly("https://github.com/" + repo, "저장소 보기: " + MailLinks.BASE_URL + "/repos/" + repo);
            assertThat(mailHtml).as("메일 HTML").contains(repo);
            Element item = dayItem(day, repo);
            assertThat(item.hasClass("rank-item--short"))
                    .as("%s W9 짧은 소개", repo)
                    .isTrue();
            assertThat(item.text()).contains(SHORT_NOTICE);
        }
        assertThat(mail.text()).as("실패한 글은 메일에 없다").doesNotContain(HOOK);
        assertThat(mailHtml).as("실패한 글은 메일에 없다").doesNotContain(HOOK);
        assertThat(day.mainText()).as("실패한 글은 W9에 없다").doesNotContain(HOOK);
        assertThat(newCard(mail.text(), NORMAL)).as("대조군: 정상 글").contains(hookOf(NORMAL));
        assertThat(dayItem(day, NORMAL).hasClass("rank-item--full"))
                .as("대조군: 정상 글")
                .isTrue();

        assertThat(adminRow(EMPTY))
                .as("입력 10만 × $4 + 출력 2천 × $20")
                .isEqualTo(new AdminRow("짧은 소개", "AI 실패 " + NO_FEATURES, "$0.44", withSections("[]"), NO_FEATURES));
        assertThat(adminRow(TITLE_ONLY))
                .isEqualTo(new AdminRow("짧은 소개", "AI 실패 " + NO_FEATURES, "$0.44", titleOnly(), NO_FEATURES));
        assertThat(adminRow(REFUSED))
                .as("거절은 청구되지 않고 다시 요청만 입력 10만 × $5 + 출력 2천 × $25")
                .isEqualTo(new AdminRow(
                        "짧은 소개", "AI 실패 " + REFUSED_NO_FEATURES, "$0.55", withSections("[]"), REFUSED_NO_FEATURES));
    }

    @Test
    @DisplayName("F-013, F-024: 빈 글 때문에 짧은 소개만 있는 레포에 레포 설명이 생기면 W10의 큰 제목이 한 문장 설명이고 본문이 깃줍 소개 기록부터다")
    void describedRepoWithoutArticleStartsWithIntroLog() throws Exception {
        runDay();
        llm.reset();
        givenDescription(EMPTY, Description.of("짧게만 소개한 레포예요.", DescriptionCategory.DEV_TOOLS));
        clock.set(DAY, LocalTime.of(8, 30));
        assertThat(describeJob(DAY).run().orElseThrow().created()).isEqualTo(1);

        Page page = open("/repos/" + EMPTY);

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.doc().select("main h1").eachText()).containsExactly("짧게만 소개한 레포예요.");
        assertThat(page.doc().select(".repo-body__about, .repo-intro, .detail-body"))
                .as("소개 글 요소")
                .isEmpty();
        assertThat(page.doc()
                        .selectFirst(".repo-body__main")
                        .child(0)
                        .select("h2")
                        .text())
                .as("본문의 첫 구역")
                .isEqualTo("깃줍 소개 기록");
        assertThat(page.mainText()).doesNotContain(HOOK);
    }

    @Test
    @DisplayName("F-038, DEC-54: 전체 소개가 있는 레포를 다시 분석해 빈 글이 오면 W9·W10의 글이 그대로이고 A2에 실패 이유가 보인다")
    void reanalysisWithoutFeaturesKeepsTheArticle() throws Exception {
        runDay();
        String article = articleHtml(NORMAL);
        String dayItem = dayItem(open("/archive/" + DAY), NORMAL).outerHtml();
        assertThat(article).contains("명령 하나로 시작해요");
        llm.reset();
        llm.forPrompt(promptKey(NORMAL), noFeatures(withSections("[]")));

        MvcResult result = postOnAdminPort("/admin/runs/" + DAY + "/repos/" + NORMAL + "/reanalyze");

        assertThat(result.getResponse().getRedirectedUrl()).contains("notice=REANALYZE_AI_FAILED");
        assertThat(modelsAsked(NORMAL)).containsExactly(LlmRequest.Model.MAIN);
        assertThat(articleHtml(NORMAL)).as("W10 소개 글").isEqualTo(article);
        assertThat(dayItem(open("/archive/" + DAY), NORMAL).outerHtml())
                .as("W9 항목")
                .isEqualTo(dayItem);
        assertThat(days.introduction(DAY, NORMAL))
                .as("화면이 쓰는 발송 때 분량 말고 분석 분량도 그대로")
                .containsEntry("volume", "FULL")
                .containsEntry("analysis_status", "DONE")
                .containsEntry("short_reason", null);
        assertThat(adminRow(NORMAL))
                .as("분량은 그대로, 비용은 처음 $0.014에 다시 분석 $0.44를 더함")
                .isEqualTo(new AdminRow("전체 소개", "", "$0.45", withSections("[]"), NO_FEATURES));
    }

    // ── 준비 ───────────────────────────────────────────────────

    /** 1~3위가 기능 설명 없는 글을 받고 4위부터는 정상 글을 받는 하루를 발송까지 돌린다. */
    private void runDay() {
        List<String> top = new ArrayList<>(List.of(EMPTY, TITLE_ONLY, REFUSED, NORMAL));
        top.addAll(names("fill", "f", 6));
        days.prepare(list(top));
        llm.forPrompt(promptKey(EMPTY), noFeatures(withSections("[]")));
        llm.forPrompt(promptKey(TITLE_ONLY), noFeatures(titleOnly()));
        llm.forPrompt(promptKey(REFUSED), Behavior.refusal("cyber", "분류기가 막았어요"), noFeatures(withSections("[]")));
        days.run(DAY);
    }

    private static Behavior noFeatures(String json) {
        return Behavior.success(json).withTokens(100_000, 2_000);
    }

    private static String titleOnly() {
        return withSections("""
                [{"title":"제목만 있어요","blocks":[]},{"title":"빈 문단이에요","blocks":[{"type":"paragraph","text":" "}]}]""");
    }

    /** {@code sections} 말고는 모든 칸에 글이 있는 응답. */
    private static String withSections(String sections) {
        return """
                {"hook":"%s","label":"빠뜨린 글","oneLiner":"%s 한 줄","easyExplanation":"%s 쉬운 설명","reason":"%s 이유",\
                "detail":{"overview":["개요예요"],"sections":%s,"extras":["작은 기능이에요"],\
                "recentChanges":[{"version":"v1","date":"2026-12-24","items":["바뀌었어요"]}],\
                "who":["누군가에게 맞아요"],"notes":["키가 필요해요"]}}""".formatted(HOOK, HOOK, HOOK, HOOK, sections);
    }

    // ── 확인 ───────────────────────────────────────────────────

    /** 그 레포로 보낸 AI 요청의 모델 선택, 보낸 순서대로. */
    private List<LlmRequest.Model> modelsAsked(String repo) {
        return llm.requests().stream()
                .filter(r -> r.userPrompt().contains(promptKey(repo)))
                .map(LlmRequest::model)
                .toList();
    }

    private static Element dayItem(Page day, String repo) {
        Element item = day.doc().getElementById(repo.replace("/", "--"));
        assertThat(item).as("W9의 %s", repo).isNotNull();
        return item;
    }

    private String articleHtml(String repo) throws Exception {
        List<Element> articles = open("/repos/" + repo).doc().select("section.repo-intro");
        assertThat(articles).as("%s W10 소개 글", repo).hasSize(1);
        return articles.getFirst().outerHtml();
    }

    /** A2의 한 레포: 분량, 짧은 소개 사유 칸, 비용, AI 원본 출력, AI 실패 이유. */
    private record AdminRow(String volume, String shortReason, String cost, String rawOutput, String failureReason) {}

    private AdminRow adminRow(String repo) throws Exception {
        Page page = Page.of(getOnAdminPort("/admin/runs/" + DAY));
        assertThat(page.status()).isEqualTo(200);
        Element row = page.doc().getElementById(repo.replace("/", "--"));
        assertThat(row).as("A2의 %s", repo).isNotNull();
        Element details = row.nextElementSibling();
        return new AdminRow(
                row.child(3).text(),
                row.child(5).text(),
                row.child(7).text(),
                below(details, "AI 원본 출력"),
                below(details, "AI 실패 이유"));
    }

    private static String below(Element details, String title) {
        Element heading = details.selectFirst("h3:containsOwn(" + title + ")");
        assertThat(heading).as("A2의 %s", title).isNotNull();
        return heading.nextElementSibling().wholeText();
    }
}
