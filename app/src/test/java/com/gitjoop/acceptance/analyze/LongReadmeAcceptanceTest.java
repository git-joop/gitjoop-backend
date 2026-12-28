package com.gitjoop.acceptance.analyze;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static com.gitjoop.acceptance.support.MultiDayRunner.returnAnalysis;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.analyze.AnalysisPrompt;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-038: 20,000자를 넘는 README의 뒤쪽에서 골라낸 부분이 전체 소개의 AI 입력과 A4에 있다 (F-058, F-038, DEC-53,
 * 02-architecture.md §2.5 "긴 README의 뒤쪽", 01-backend-setup.md §5.1 "README 뒤쪽 절").
 *
 * <p>하루는 {@link MultiDayRunner}가 실제 하루 배치로 돌린다. 어떤 부분을 고르는지는 BE-130·BE-132의 단위 테스트가 본다.
 */
@DisplayName("F-058 긴 README의 뒤쪽")
class LongReadmeAcceptanceTest extends AcceptanceTest {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 12, 1);
    /** 마지막으로 탑10에 있던 날에서 12일 뒤라 다시 돌아온 레포가 되는 날. */
    private static final LocalDate RETURN_DAY = LocalDate.of(2026, 12, 13);

    private static final String TARGET = "long/target";

    /** {@code gitjoop.llm.max-input-chars}의 기본값. */
    private static final int LIMIT = 20_000;

    private static final String LICENSE = "The ee/ folder needs a paid license.";
    private static final String UNRELATED = "The scheduler hands jobs to three workers.";
    private static final String TELEMETRY = "Install pings send your email address by default.";

    private static final String TAIL = "\n## Commercial License\n\n" + LICENSE + "\n\n## Architecture\n\n" + UNRELATED
            + "\n\n## Telemetry\n\n" + TELEMETRY;

    private static final List<String> BOTH_PARTS =
            List.of("Commercial License → " + LICENSE, "Telemetry → " + TELEMETRY);

    private static final Pattern README_PART =
            Pattern.compile("<readme_part heading=\"([^\"]*)\">\\n(.*?)\\n</readme_part>", Pattern.DOTALL);

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    @Test
    @DisplayName("F-058, F-036, F-038: 뒤쪽의 라이선스·데이터 부분만 AI 입력과 A4에 있고, 사이의 상관없는 글은 없으며, 다시 분석도 같은 입력이다")
    void tailPartsAreInTheInputAndInputView() throws Exception {
        prepare(TARGET);
        givenReadme(TARGET, head(LIMIT) + TAIL);
        github.givenDocument(TARGET, "docs/faq.md", "FAQ 본문");
        days.run(FIRST_DAY);

        String message = messageFor(TARGET);
        assertThat(partsIn(message)).containsExactlyElementsOf(BOTH_PARTS);
        assertThat(message)
                .as("README는 앞부분만 넣는다")
                .contains("(글이 길어 앞 20000자만 넣었어요. 전체 " + (LIMIT + TAIL.length()) + "자)")
                .doesNotContain("Architecture", UNRELATED);
        assertThat(message.indexOf("## README 뒤쪽에서 골라낸 부분 (2곳)"))
                .as("README 뒤, 레포 문서 앞")
                .isGreaterThan(message.indexOf("</readme>"))
                .isLessThan(message.indexOf("## 저장소 문서 (1개)"));
        String shown = inputView(TARGET);
        assertThat(partsIn(shown)).as("A4").containsExactlyElementsOf(BOTH_PARTS);
        assertThat(shown).as("A4").doesNotContain("Architecture", UNRELATED);

        llm.reset();
        llm.forPrompt(promptKey(TARGET), Behavior.success(MultiDayRunner.analysis(TARGET)));
        MvcResult reanalyzed = postOnAdminPort("/admin/runs/" + FIRST_DAY + "/repos/" + TARGET + "/reanalyze");

        assertThat(reanalyzed.getResponse().getRedirectedUrl()).contains("notice=REANALYZED");
        assertThat(messageFor(TARGET)).as("다시 분석의 AI 입력").isEqualTo(message);
    }

    @Test
    @DisplayName("F-058: 같은 글이 20,000자면 골라낸 부분이 없고 20,001자면 넘친 1자가 든 부분이 있으며, 뒤쪽에 맞는 부분이 없는 긴 README에도 없다")
    void noPartsWithinTheLimitOrWithoutMatches() {
        String atLimit = "long/exact";
        String overByOne = "long/over";
        String noMatch = "long/plain";
        prepare(atLimit, overByOne, noMatch);
        givenReadme(atLimit, head(LIMIT - TAIL.length()) + TAIL);
        givenReadme(overByOne, head(LIMIT + 1 - TAIL.length()) + TAIL);
        givenReadme(noMatch, head(LIMIT) + "\n## Architecture\n\n" + UNRELATED);

        days.run(FIRST_DAY);

        assertThat(messageFor(atLimit))
                .as("한도 안이면 글 전체가 README 자리에 있다")
                .contains(TAIL + "\n</readme>")
                .doesNotContain("readme_part", "골라낸 부분", "글이 길어");
        assertThat(partsIn(messageFor(overByOne))).containsExactly("Telemetry → .");
        assertThat(messageFor(noMatch))
                .contains("(글이 길어 앞 20000자만 넣었어요.")
                .doesNotContain("readme_part", "골라낸 부분", UNRELATED);
    }

    @Test
    @DisplayName("F-058, F-022: 다시 돌아온 소개의 AI 입력에는 긴 README라도 골라낸 부분이 없다")
    void returnedIntroHasNoTailParts() {
        String newcomer = "fresh/newcomer";
        prepare(TARGET);
        givenReadme(TARGET, head(LIMIT) + TAIL);
        days.run(FIRST_DAY);
        assertThat(partsIn(messageFor(TARGET))).as("준비: 처음 소개한 날").hasSize(2);

        days.prepare(list(top("later", TARGET, newcomer)));
        String changed = "# 새 제목\n\n브라우저 확장 지원\n" + head(LIMIT) + TAIL;
        givenReadme(TARGET, changed);
        givenReadme(newcomer, changed);
        llm.forPrompt(promptKey(TARGET), Behavior.success(returnAnalysis("확장이 생겼어요", "브라우저 확장이 생겼어요.", "readme")));
        days.run(RETURN_DAY);

        assertThat(days.introduction(RETURN_DAY, TARGET))
                .containsEntry("entry_kind", "RETURNED")
                .containsEntry("volume", "RETURN")
                .containsEntry("analysis_status", "DONE");
        assertThat(messageFor(TARGET)).contains("+브라우저 확장 지원").doesNotContain("readme_part", "골라낸 부분");
        assertThat(partsIn(messageFor(newcomer)))
                .as("대조군: 같은 날 같은 README의 새 레포")
                .containsExactlyElementsOf(BOTH_PARTS);
    }

    // ── 준비 ───────────────────────────────────────────────────

    private void prepare(String... repos) {
        days.prepare(list(top("first", repos)));
    }

    /** {@code repos}가 1위부터이고 나머지는 {@code owner/x..}인 탑10. */
    private static List<String> top(String owner, String... repos) {
        List<String> top = new ArrayList<>(List.of(repos));
        top.addAll(names(owner, "x", 10 - repos.length));
        return top;
    }

    private void givenReadme(String repo, String readme) {
        github.givenRepo(repo, RepoResponse.of(repo).withReadme(readme));
    }

    /** 고를 낱말이 없는 {@code length}자 앞부분. 줄바꿈으로 끝난다. */
    private static String head(int length) {
        String text = "# 긴 레포\n\n" + "명령 하나로 시작하는 줄이에요.\n".repeat(length / 10);
        return text.substring(0, length - 1) + "\n";
    }

    // ── 확인 ───────────────────────────────────────────────────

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

    /** 골라낸 부분: {@code 소제목 → 글}, 나온 순서대로. */
    private static List<String> partsIn(String message) {
        return README_PART
                .matcher(message)
                .results()
                .map(part -> part.group(1) + " → " + part.group(2))
                .toList();
    }

    /** A4의 사용자 프롬프트. */
    private String inputView(String repo) throws Exception {
        MvcResult result = getOnAdminPort("/admin/runs/" + FIRST_DAY + "/repos/" + repo + "/input");
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        List<Element> prompts = Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .select("pre.prompt");
        assertThat(prompts).as("A4의 시스템·사용자 프롬프트").hasSize(2);
        return prompts.getLast().wholeText();
    }
}
