package com.gitjoop.acceptance.analyze;

import static com.gitjoop.acceptance.support.MultiDayRunner.hookOf;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.newCard;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static com.gitjoop.acceptance.support.MultiDayRunner.returnAnalysis;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeGitHubClient.Call;
import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.analyze.AnalysisPrompt;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-036·TE-038: 전체 소개의 AI 입력에 드는 레포 문서(F-057, F-022, F-038, DEC-51, DEC-53, 02-architecture.md §2.5 "3단계 레포 문서").
 *
 * <p>하루는 {@link MultiDayRunner}가 실제 하루 배치로 돌린다. 문서를 요청했는지는 가짜 GitHub의 요청 기록으로 본다. 어떤 문서를 고르는지는
 * BE-121의 단위 테스트가, 문서 글의 자르기·구분자와 A4 화면은 {@code admin/AdminRunsAcceptanceTest}가 본다.
 */
@DisplayName("F-057 레포 문서")
class RepoDocumentAcceptanceTest extends AcceptanceTest {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 12, 1);
    private static final LocalDate STAY_DAY = LocalDate.of(2026, 12, 2);
    /** 마지막으로 탑10에 있던 날에서 11일 뒤라 다시 돌아온 레포가 되는 날. */
    private static final LocalDate RETURN_DAY = LocalDate.of(2026, 12, 13);

    private static final String TARGET = "docs/target";

    private static final String SECURITY = "docs/security.md";
    private static final String PRICING = "docs/pricing.md";
    private static final String FAQ = "docs/faq.md";
    /** 고르지 않는 문서: 문서 폴더 안의 {@code api} 폴더. */
    private static final String NOT_CHOSEN = "docs/api/usage.md";

    private static final List<String> CHOSEN = List.of(SECURITY, PRICING, FAQ);

    private static final Pattern REPO_DOC =
            Pattern.compile("<repo_doc path=\"([^\"]*)\">\\n(.*?)\\n</repo_doc>", Pattern.DOTALL);

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    // ── 문서를 받는 레포와 받지 않는 레포 ────────────────────────────

    @Test
    @DisplayName("F-057, F-038: 전체 소개의 AI 입력에 고른 문서가 경로와 함께 있고, 다시 분석은 GitHub에 묻지 않고 같은 입력을 쓴다")
    void fullIntroInputHasChosenDocumentsWithPaths() throws Exception {
        days.prepare(list(top("first", TARGET)));
        givenDocuments(TARGET);
        days.run(FIRST_DAY);

        assertThat(days.introduction(FIRST_DAY, TARGET)).containsEntry("volume", "FULL");
        assertThat(github.documentCallsFor(TARGET))
                .as("파일 목록 1번, 고른 문서마다 1번")
                .containsExactly(
                        new Call("fetchFiles", TARGET, ""),
                        new Call("fetchDocument", TARGET, SECURITY),
                        new Call("fetchDocument", TARGET, PRICING),
                        new Call("fetchDocument", TARGET, FAQ));
        String message = messageFor(TARGET);
        assertThat(documentsIn(message)).containsExactlyElementsOf(expected(CHOSEN));
        assertThat(message).contains("## 저장소 문서 (3개)").doesNotContain(NOT_CHOSEN, bodyOf(NOT_CHOSEN));

        github.reset();
        llm.reset();
        llm.forPrompt(promptKey(TARGET), Behavior.success(MultiDayRunner.analysis(TARGET)));
        assertThat(postOnAdminPort("/admin/runs/" + FIRST_DAY + "/repos/" + TARGET + "/reanalyze")
                        .getResponse()
                        .getRedirectedUrl())
                .contains("notice=REANALYZED");

        assertThat(messageFor(TARGET)).as("다시 분석의 AI 입력").isEqualTo(message);
        assertThat(github.calls()).as("다시 분석의 GitHub 요청").isEmpty();
    }

    @Test
    @DisplayName("F-057: 문서가 있어도 계속 있는 레포와 다시 돌아온 레포에는 파일 목록·문서 요청이 없다")
    void stayingAndReturnedReposRequestNoDocuments() {
        String newOnStayDay = "docs/newcomer";
        String newOnReturnDay = "docs/another";
        List<String> first = top("first", TARGET);
        days.prepare(list(first));
        givenDocuments(TARGET);
        days.run(FIRST_DAY);
        assertThat(github.documentCallsFor(TARGET)).as("준비: 처음 소개한 날의 요청").hasSize(4);

        List<String> second = new ArrayList<>(first);
        second.set(9, newOnStayDay);
        days.prepare(list(second));
        givenDocuments(TARGET);
        givenDocuments(newOnStayDay);
        days.run(STAY_DAY);

        assertThat(days.introduction(STAY_DAY, TARGET))
                .containsEntry("entry_kind", "STAYING")
                .containsEntry("volume", "LINE");
        assertThat(callMethods(TARGET)).as("계속 있는 레포도 상세 수집은 한다").contains("fetchReadme");
        assertThat(github.documentCallsFor(TARGET)).as("계속 있는 레포의 문서 요청").isEmpty();
        assertThat(github.documentCallsFor(newOnStayDay)).as("대조군: 같은 날 새 레포").hasSize(4);

        days.prepare(list(top("later", TARGET, newOnReturnDay)));
        github.givenRepo(TARGET, RepoResponse.of(TARGET).withReadme("# 다시\n\n브라우저 확장 지원\n"));
        givenDocuments(TARGET);
        givenDocuments(newOnReturnDay);
        llm.forPrompt(promptKey(TARGET), Behavior.success(returnAnalysis("확장이 생겼어요", "브라우저 확장이 생겼어요.", "readme")));
        days.run(RETURN_DAY);

        assertThat(days.introduction(RETURN_DAY, TARGET))
                .containsEntry("entry_kind", "RETURNED")
                .containsEntry("volume", "RETURN")
                .containsEntry("analysis_status", "DONE");
        assertThat(callMethods(TARGET)).as("다시 돌아온 레포도 상세 수집은 한다").contains("fetchReadme");
        assertThat(github.documentCallsFor(TARGET)).as("다시 돌아온 레포의 문서 요청").isEmpty();
        assertThat(messageFor(TARGET)).contains("+브라우저 확장 지원").doesNotContain("repo_doc", "저장소 문서");
        assertThat(github.documentCallsFor(newOnReturnDay)).as("대조군: 같은 날 새 레포").hasSize(4);
    }

    @Test
    @DisplayName(
            "F-057, DEC-53: 저작자 표시 photo-credits는 넘기지 않고 pricing-credits는 넘기며, 맨 위 SECURITY.md가 신고 안내뿐이면 버리고 신고 절이 든 docs/security.md를 넘긴다")
    void creditsAndReportingGuidesAreLeftOut() {
        String photoCredits = "docs/photo-credits.txt";
        String pricingCredits = "docs/pricing-credits.mdx";
        String reporting = "SECURITY.md";
        String reportingGuide = "# Security Policy\n\n## Reporting a Vulnerability\n\n"
                + "Please report privately and wait for our reply.\n".repeat(110);
        String securityWithReporting = "# Security\n\n## 권한\n\n" + "작업 폴더 안의 파일만 읽고 써요.\n".repeat(30)
                + "\n## Reporting a Vulnerability\n\nPlease report privately.";
        assertThat(reportingGuide).hasSizeGreaterThan(5_000);
        days.prepare(list(top("first", TARGET)));
        github.givenDocument(TARGET, photoCredits, bodyOf(photoCredits));
        github.givenDocument(TARGET, pricingCredits, bodyOf(pricingCredits));
        github.givenDocument(TARGET, reporting, reportingGuide);
        github.givenDocument(TARGET, SECURITY, securityWithReporting);

        days.run(FIRST_DAY);

        assertThat(github.documentCallsFor(TARGET))
                .as("신고 안내는 받아 본 뒤 버리고 같은 종류의 다음 문서를 받는다")
                .containsExactly(
                        new Call("fetchFiles", TARGET, ""),
                        new Call("fetchDocument", TARGET, reporting),
                        new Call("fetchDocument", TARGET, SECURITY),
                        new Call("fetchDocument", TARGET, pricingCredits));
        String message = messageFor(TARGET);
        assertThat(documentsIn(message))
                .containsExactly(
                        SECURITY + " → " + securityWithReporting, pricingCredits + " → " + bodyOf(pricingCredits));
        assertThat(message).doesNotContain(photoCredits, "wait for our reply");
    }

    // ── 문서를 받지 못한 레포 ──────────────────────────────────────

    @Test
    @DisplayName("F-057: 문서가 없는 레포는 README만으로 전체 소개되고 메일이 나간다")
    void repoWithoutDocumentsIsFullyIntroduced() {
        days.prepare(list(top("first", TARGET)));

        days.run(FIRST_DAY);

        assertThat(github.documentCallsFor(TARGET)).containsExactly(new Call("fetchFiles", TARGET, ""));
        assertFullIntroInMail(List.of());
    }

    @Test
    @DisplayName("F-057: 파일 목록을 받지 못한 레포는 문서 없이 전체 소개되고 메일이 나간다")
    void fileListFailureKeepsFullIntro() {
        days.prepare(list(top("first", TARGET)));
        givenDocuments(TARGET);
        github.givenFileListFailure(TARGET);

        days.run(FIRST_DAY);

        assertThat(github.documentCallsFor(TARGET)).containsExactly(new Call("fetchFiles", TARGET, ""));
        assertFullIntroInMail(List.of());
    }

    @Test
    @DisplayName("F-057: 문서 하나를 받다 실패한 레포는 더 요청하지 않고, 먼저 받은 문서만으로 전체 소개되고 메일이 나간다")
    void oneDocumentFailureKeepsEarlierDocumentsAndFullIntro() {
        days.prepare(list(top("first", TARGET)));
        givenDocuments(TARGET);
        github.givenDocumentFailure(TARGET, PRICING);

        days.run(FIRST_DAY);

        assertThat(github.documentCallsFor(TARGET))
                .containsExactly(
                        new Call("fetchFiles", TARGET, ""),
                        new Call("fetchDocument", TARGET, SECURITY),
                        new Call("fetchDocument", TARGET, PRICING));
        assertFullIntroInMail(List.of(SECURITY));
    }

    /**
     * {@link #TARGET}이 README와 {@code paths} 문서로 분석돼 전체 소개이고, 그날 정기 메일의 HTML·텍스트에 그 글이 있으며 운영자
     * 알림이 없다.
     */
    private void assertFullIntroInMail(List<String> paths) {
        assertThat(days.introduction(FIRST_DAY, TARGET))
                .containsEntry("volume", "FULL")
                .containsEntry("analysis_status", "DONE")
                .containsEntry("short_reason", null);
        String message = messageFor(TARGET);
        assertThat(message).contains("<readme>", RepoResponse.of(TARGET).readme());
        assertThat(documentsIn(message)).containsExactlyElementsOf(expected(paths));
        if (paths.isEmpty()) {
            assertThat(message).doesNotContain("repo_doc", "## 저장소 문서");
        }
        OutgoingMail mail = days.mailOn(FIRST_DAY);
        assertThat(newCard(mail.text(), TARGET)).as("메일 텍스트의 전체 소개").contains(hookOf(TARGET));
        assertThat(Jsoup.parse(mail.html()).text()).as("메일 HTML의 전체 소개").contains(hookOf(TARGET));
        assertThat(operatorAlerts.sent()).as("운영자 알림").isEmpty();
    }

    // ── 준비 ───────────────────────────────────────────────────

    /** {@code repos}가 1위부터이고 나머지는 {@code owner/x..}인 탑10. */
    private static List<String> top(String owner, String... repos) {
        List<String> top = new ArrayList<>(List.of(repos));
        top.addAll(names(owner, "x", 10 - repos.length));
        return top;
    }

    /** 고를 문서 3개와 고르지 않을 문서 1개. 파일 목록의 차례는 받는 차례와 다르다. */
    private void givenDocuments(String repo) {
        for (String path : List.of(NOT_CHOSEN, FAQ, PRICING, SECURITY)) {
            github.givenDocument(repo, path, bodyOf(path));
        }
    }

    private static String bodyOf(String path) {
        return path + " 문서의 본문이에요.";
    }

    private static List<String> expected(List<String> paths) {
        return paths.stream().map(path -> path + " → " + bodyOf(path)).toList();
    }

    // ── 확인 ───────────────────────────────────────────────────

    private List<String> callMethods(String repo) {
        return github.calls().stream()
                .filter(c -> c.fullName().equals(repo))
                .map(Call::method)
                .toList();
    }

    /** 그 레포의 AI 분석 요청 1건의 사용자 메시지. */
    private String messageFor(String repo) {
        List<String> messages = llm.requests().stream()
                .filter(r -> List.of(AnalysisPrompt.SYSTEM_PROMPT, AnalysisPrompt.RETURN_SYSTEM_PROMPT)
                        .contains(r.systemPrompt()))
                .map(LlmRequest::userPrompt)
                .filter(m -> m.contains(promptKey(repo)))
                .toList();
        assertThat(messages).as("%s AI 분석 요청", repo).hasSize(1);
        return messages.getFirst();
    }

    /** 사용자 메시지의 레포 문서: {@code 경로 → 글}, 나온 순서대로. */
    private static List<String> documentsIn(String message) {
        return REPO_DOC.matcher(message)
                .results()
                .map((MatchResult doc) -> doc.group(1) + " → " + doc.group(2))
                .toList();
    }
}
