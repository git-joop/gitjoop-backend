package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeLlmClient;
import com.gitjoop.batch.describe.DescribeJob;
import com.gitjoop.core.describe.DescriptionCategory;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 레포 설명 인수 테스트 (TE-017, F-049): {@code since} 이후 소개된 레포에 레포 설명이 생기고 W10에 보인다. README가 일부 바뀌면
 * 판단(JUDGE) → 고쳐 쓰기(REWRITE) → W10 설명 변경 내역에 한 줄. 공백·줄바꿈만 다르면 판단하지 않는다(TE-021). 하루 AI 비용 한도를 넘기면 남은 레포는 미뤄졌다가 다음 날 다시.
 * {@code since}가 비면 레포 설명을 만들지 않는다. AI는 가짜({@code FakeLlmClient}) 응답이다.
 */
class RepoDescriptionAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 11, 20);
    private static final LocalDate DAY_2 = LocalDate.of(2026, 11, 21);
    private static final LocalTime JOB_TIME = LocalTime.of(8, 30);

    @Autowired
    DescribeJob appDescribeJob;

    private DescribeJob.Summary runOn(LocalDate day, LocalDate since) {
        clock.set(day, JOB_TIME);
        return describeJob(since).run().orElseThrow();
    }

    /** W10 설명 변경 내역 줄(날짜 + 한 줄), 최신순. */
    private static List<String> changes(Page repoPage) {
        return repoPage.doc().select("ul.change-list li.change-list__row").stream()
                .map(Element::text)
                .toList();
    }

    @Test
    void F049_since_이후_소개된_레포에만_레포_설명이_생기고_W10에_보인다() throws Exception {
        publishDay(LocalDate.of(2026, 11, 10), "old/one");
        publishDay(DAY_1, "new/one");
        givenDescription("old/one", Description.of("옛 레포 한 문장", DescriptionCategory.OTHER));
        givenDescription(
                "new/one",
                Description.of("새 레포를 한 문장으로", DescriptionCategory.DEV_TOOLS)
                        .withFeatures(List.of("빠른 검사", "자동 고침", "설정 없음")));

        DescribeJob.Summary summary = runOn(DAY_1, LocalDate.of(2026, 11, 15));

        assertThat(summary.created()).isEqualTo(1);
        assertThat(llm.requestsContaining(describePromptOf("old/one")))
                .as("since 앞에만 소개된 레포는 AI에 묻지 않는다")
                .isZero();
        Page created = open("/repos/new/one");
        assertThat(created.doc().selectFirst(".repo-head__summary").text()).isEqualTo("새 레포를 한 문장으로");
        assertThat(created.doc().selectFirst(".repo-head__tag").text()).isEqualTo("개발 도구");
        assertThat(created.doc().select("ul.repo-features li").stream().map(Element::text))
                .containsExactly("빠른 검사", "자동 고침", "설정 없음");
        assertThat(changes(created)).containsExactly("2026년 11월 20일 깃줍이 이 레포 설명을 처음 썼어요.");

        Page untouched = open("/repos/old/one");
        assertThat(untouched.sectionTitles()).doesNotContain("주요 기능", "어떤 레포인가요", "설명 변경 내역");
    }

    @Test
    void F049_README가_일부_바뀌면_판단하고_고쳐_써서_W10_변경_내역에_한_줄이_더해진다() throws Exception {
        String repo = "pdf/kit";
        publishDay(DAY_1, repo);
        givenDescription(repo, Description.of("PDF를 다루는 도구", DescriptionCategory.DOCS));
        assertThat(runOn(DAY_1, DAY_1).created()).isEqualTo(1);

        long day2 = publishDay(DAY_2, repo).runId();
        changeReadme(day2, repo, readme(repo).replace("README line 5 of " + repo, "Now exports PDF to EPUB"));
        givenJudgement(repo, true);
        givenDescription(
                repo,
                Description.of("PDF와 EPUB을 다루는 도구", DescriptionCategory.DOCS).withChangeNote("EPUB 내보내기가 추가됐어요"));

        DescribeJob.Summary summary = runOn(DAY_2, DAY_1);

        assertThat(summary.judged()).as("README 일부 변경 → 판단 1번").isEqualTo(1);
        assertThat(summary.rewritten()).as("영향 있음 → 고쳐 쓰기").isEqualTo(1);
        assertThat(llm.requestsContaining(judgePromptOf(repo))).isEqualTo(1);
        assertThat(llm.requests().getLast().userPrompt())
                .as("고쳐 쓰기 요청에 바뀐 부분이 들어 있다")
                .contains("고쳐 써", "Now exports PDF to EPUB");
        Page page = open("/repos/" + repo);
        assertThat(page.doc().selectFirst(".repo-head__summary").text()).isEqualTo("PDF와 EPUB을 다루는 도구");
        assertThat(changes(page))
                .containsExactly("2026년 11월 21일 EPUB 내보내기가 추가됐어요", "2026년 11월 20일 깃줍이 이 레포 설명을 처음 썼어요.");
        assertThat(page.mainText()).contains("설명 고친 날 2026년 11월 21일");
    }

    @Test
    void F049_README_변화가_설명에_영향이_없다고_판단하면_고쳐_쓰지_않는다() throws Exception {
        String repo = "badge/only";
        publishDay(DAY_1, repo);
        givenDescription(repo, Description.of("배지 레포", DescriptionCategory.OTHER));
        runOn(DAY_1, DAY_1);

        long day2 = publishDay(DAY_2, repo).runId();
        changeReadme(day2, repo, readme(repo).replace("README line 1 of " + repo, "![build](badge.svg)"));
        givenJudgement(repo, false);

        DescribeJob.Summary summary = runOn(DAY_2, DAY_1);

        assertThat(summary.judged()).isEqualTo(1);
        assertThat(summary.rewritten()).isZero();
        assertThat(changes(open("/repos/" + repo))).containsExactly("2026년 11월 20일 깃줍이 이 레포 설명을 처음 썼어요.");
    }

    @Test
    void F049_README가_공백_줄바꿈만_다르면_판단하지_않고_설명도_그대로다() throws Exception {
        String repo = "space/only";
        publishDay(DAY_1, repo);
        givenDescription(repo, Description.of("공백 레포", DescriptionCategory.OTHER));
        assertThat(runOn(DAY_1, DAY_1).created()).isEqualTo(1);
        Page before = open("/repos/" + repo);
        String summaryBefore = before.doc().selectFirst(".repo-head__summary").text();
        List<String> changesBefore = changes(before);

        long day2 = publishDay(DAY_2, repo).runId();
        String spacedOnly = readme(repo)
                .replace("README line 2 of " + repo, "README line 2 of " + repo + "   ")
                .replace("README line 4 of " + repo, "README line 4 of " + repo + "\n\n")
                .replace("README line 6 of", "README  line 6 of");
        assertThat(spacedOnly).as("README 글자는 공백·줄바꿈만 다르다").isNotEqualTo(readme(repo));
        changeReadme(day2, repo, spacedOnly);
        givenJudgement(repo, true);
        givenDescription(repo, Description.of("바뀌면 안 되는 설명", DescriptionCategory.OTHER));

        DescribeJob.Summary summary = runOn(DAY_2, DAY_1);

        assertThat(summary.judged()).as("공백·줄바꿈만 다름 → 판단 안 함").isZero();
        assertThat(summary.rewritten()).as("공백·줄바꿈만 다름 → 고쳐 쓰지 않음").isZero();
        assertThat(llm.requestsContaining(judgePromptOf(repo)))
                .as("판단 프롬프트 AI 요청이 없다")
                .isZero();
        Page after = open("/repos/" + repo);
        assertThat(after.doc().selectFirst(".repo-head__summary").text())
                .as("한 문장 설명 그대로")
                .isEqualTo(summaryBefore)
                .isEqualTo("공백 레포");
        assertThat(changes(after)).as("설명 변경 내역 그대로").isEqualTo(changesBefore);
    }

    @Test
    void F049_하루_AI_비용_한도를_넘기면_남은_레포는_미뤄졌다가_다음_날_다시_만든다() throws Exception {
        publishDay(DAY_1, "cost/first", "cost/second");
        // 1위 응답 하나로 하루 한도($5)를 넘긴다: 출력 100만 토큰 × $20/Mtok
        llm.forPrompt(
                describePromptOf("cost/first"),
                FakeLlmClient.Behavior.success(Description.of("비싼 레포", DescriptionCategory.OTHER)
                                .json())
                        .withTokens(1_000, 1_000_000));
        givenDescription("cost/second", Description.of("미뤄진 레포", DescriptionCategory.OTHER));

        DescribeJob.Summary first = runOn(DAY_1, DAY_1);

        assertThat(first.created()).isEqualTo(1);
        assertThat(first.skippedCost()).as("한도를 넘어 2위 레포는 미룸").isEqualTo(1);
        assertThat(llm.requestsContaining(describePromptOf("cost/second"))).isZero();
        assertThat(open("/repos/cost/second").sectionTitles()).doesNotContain("주요 기능");
        String admin =
                getOnAdminPort("/admin/repos/cost/second").getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(admin).as("관리 페이지(A7)에 한도로 미룬 호출이 보인다").contains("한도로 미룸");
        assertThat(operatorAlerts.sent()).as("레포 설명 한도는 알림을 보내지 않는다").isEmpty();

        DescribeJob.Summary next = runOn(DAY_2, DAY_1);

        assertThat(next.created()).as("다음 날 다시 시도해 만든다").isEqualTo(1);
        Page page = open("/repos/cost/second");
        assertThat(page.doc().selectFirst(".repo-head__summary").text()).isEqualTo("미뤄진 레포");
        assertThat(changes(page)).containsExactly("2026년 11월 21일 깃줍이 이 레포 설명을 처음 썼어요.");
    }

    @Test
    void F049_since가_비면_레포_설명을_만들지_않는다() throws Exception {
        publishDay(DAY_1, "off/repo");
        givenDescription("off/repo", Description.of("만들면 안 되는 설명", DescriptionCategory.OTHER));
        clock.set(DAY_1, JOB_TIME);

        assertThat(appDescribeJob.enabled())
                .as("인수 테스트 앱은 gitjoop.describe.since가 비어 있다")
                .isFalse();
        assertThat(appDescribeJob.run()).isEmpty();
        var result = postOnAdminPort("/admin/repo-descriptions/run");
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/admin/repos?notice=DESCRIBE_DISABLED");

        assertThat(llm.requests()).as("AI를 부르지 않는다").isEmpty();
        Page page = open("/repos/off/repo");
        assertThat(page.sectionTitles()).doesNotContain("주요 기능", "어떤 레포인가요", "설명 변경 내역");
        assertThat(jdbc.queryForObject("select count(*) from repo_description", Long.class))
                .isZero();
    }
}
