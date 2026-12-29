package com.gitjoop.acceptance.repoarchive;

import static com.gitjoop.acceptance.support.MultiDayRunner.concat;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.preheader;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static com.gitjoop.acceptance.support.MultiDayRunner.returnAnalysis;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.FakeRepoImageClient;
import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * TE-040 (DEC-56, F-012, F-016, F-031, F-047, F-051): 실제 하루 배치·레포 정보 갱신·레포 설명 작업을 마친 앱의 메일, 공개 화면, 관리 화면에
 * "레포"가 없고("모노레포"와 {@code <pre>} 안은 제외), AI에 보낸 요청에 "저장소"라고 쓰는 규칙이 있으며, "저장소"로 찾을 수 있다.
 *
 * <p>테스트가 넣는 AI 글과 README에는 "레포"를 쓰지 않는다. 그래서 나온 "레포"는 모두 앱이 쓴 글이다. 화면이 비어서 통과하지 않게
 * 화면마다 그 화면에만 있는 글을 함께 확인한다.
 */
@DisplayName("DEC-56 앱 전체의 \"저장소\" 문구")
class StorageWordAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate FIRST = LocalDate.of(2026, 12, 1);
    private static final LocalDate NO_NEW = LocalDate.of(2026, 12, 2);
    private static final LocalDate BEFORE = LocalDate.of(2026, 12, 12);
    private static final LocalDate MIXED = LocalDate.of(2026, 12, 13);

    private static final String BACK = "back/changed";
    private static final String BACK_SAME = "back/same";
    private static final String FRESH = "fresh/full";
    private static final String FRESH_SHORT = "fresh/short";
    private static final String READER = "storage-word@example.com";
    private static final String IMAGE_URL = FakeRepoImageClient.HOST + "123456/abcdef";

    private static final String NO_NEW_TITLE = "오늘은 새로 주운 저장소가 없어요";
    private static final String NO_NEW_LINE = "전에 주운 저장소들이 탑10을 지키고 있어요.";

    private static final Pattern OLD_WORD = Pattern.compile(".{0,20}(?<!모노)레포.{0,20}", Pattern.DOTALL);

    /** 04-ui-design.md §8.5 "저장소"라고 쓰기. */
    private static final List<String> STORAGE_RULE = List.of(
            "\"레포\"라고 쓰지 말고 \"저장소\"라고 써.", "한 문장에 \"저장소\"를 되풀이하지 마.", "데이터를 저장하는 곳으로 읽힐 수 있으면 \"GitHub 저장소\"라고 쓰거나");

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    // ── 문구 ───────────────────────────────────────────────────

    @Test
    @DisplayName("TE-040: 정기 메일(제목·미리보기 문구·HTML·텍스트)과 환영 메일에 \"레포\"가 없고, 새로 들어온 것이 0개인 날의 메일과 W9에 새 두 문장이 있다")
    void mailsSayStorage() throws Exception {
        runFourDays();

        Map<String, OutgoingMail> mails = new LinkedHashMap<>();
        for (LocalDate date : List.of(FIRST, NO_NEW, MIXED)) {
            mails.put(date + " 정기 메일", days.mailOn(date));
        }
        mails.put("환영 메일", welcomeMail());

        SoftAssertions soft = new SoftAssertions();
        mails.forEach((name, mail) -> {
            soft.assertThat(oldWords(mail.subject())).as("%s 제목", name).isEmpty();
            soft.assertThat(preheader(mail.html())).as("%s 미리보기 문구", name).isNotBlank();
            soft.assertThat(oldWords(preheader(mail.html())))
                    .as("%s 미리보기 문구", name)
                    .isEmpty();
            assertStorageOnly(soft, name + " HTML", mail.html(), "자세한 분석 보기");
            soft.assertThat(mail.text()).as("%s 텍스트", name).contains("저장소");
            soft.assertThat(oldWords(mail.text())).as("%s 텍스트", name).isEmpty();
        });
        OutgoingMail noNew = days.mailOn(NO_NEW);
        soft.assertThat(Jsoup.parse(noNew.html()).select("p").eachText())
                .as("0개인 날 메일 HTML")
                .containsSubsequence(NO_NEW_TITLE, NO_NEW_LINE);
        soft.assertThat(noNew.text()).as("0개인 날 메일 텍스트").containsSubsequence(NO_NEW_TITLE, NO_NEW_LINE);
        soft.assertThat(open("/archive/" + NO_NEW)
                        .doc()
                        .select("main .empty-handed p")
                        .eachText())
                .as("0개인 날 W9")
                .containsExactly(NO_NEW_TITLE, NO_NEW_LINE);
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-040: 첫 화면, W8, W9, W10, W13과 관리 화면 A1·A2·A6·A7의 글자·제목·설명·대체 글·입력 안내에 \"레포\"가 없다")
    void screensSayStorage() throws Exception {
        runFourDays();
        runRepoInfoAndDescriptions();

        SoftAssertions soft = new SoftAssertions();
        Map<String, String> screens = new LinkedHashMap<>();
        screens.put("/", "이런 저장소도 주웠어요");
        screens.put("/archive/dates", "새 저장소 없음");
        screens.put("/archive/dates?month=2026-12", "새 저장소 10개");
        screens.put("/archive/" + FIRST, "새로 들어온 저장소");
        screens.put("/archive/" + NO_NEW, NO_NEW_TITLE);
        screens.put("/archive/" + MIXED, "계속 있는 저장소");
        screens.put("/repos/" + FRESH, "비슷한 저장소");
        screens.put("/repos/" + BACK, "저장소 정보");
        screens.put("/repos/" + FRESH_SHORT, "짧은 소개만 보낸 날");
        screens.put("/archive", "깃줍이 주운 저장소");
        screens.put("/archive?q=검사", "저장소 설명");
        screens.put("/archive?q=없는말xyz", "맞는 저장소가 없어요");
        for (Map.Entry<String, String> screen : screens.entrySet()) {
            Page page = open(screen.getKey());
            soft.assertThat(page.status()).as(screen.getKey()).isEqualTo(200);
            assertStorageOnly(soft, screen.getKey(), page.html(), screen.getValue());
        }

        Map<String, String> admin = new LinkedHashMap<>();
        admin.put("/admin", "운영 현황");
        admin.put("/admin/runs", "새로 들어온 저장소");
        admin.put("/admin/runs/" + MIXED, FRESH_SHORT);
        admin.put("/admin/repos", "저장소 설명 작업 실행");
        admin.put("/admin/repos?notice=REPO_INFO_STARTED", "저장소 정보 갱신 실행");
        admin.put("/admin/repos?q=없는이름xyz", "찾는 이름의 저장소가 없어요.");
        admin.put("/admin/repos/" + FRESH, "저장소 설명 다시 만들기");
        admin.put("/admin/repos/" + FRESH_SHORT, "아직 저장소 설명이 없어요.");
        for (Map.Entry<String, String> screen : admin.entrySet()) {
            Page page = Page.of(getOnAdminPort(screen.getKey()));
            soft.assertThat(page.status()).as(screen.getKey()).isEqualTo(200);
            assertStorageOnly(soft, screen.getKey(), page.html(), screen.getValue());
        }
        soft.assertThat(open("/repos/" + FRESH).doc().select("main img.repo-image"))
                .as("이미지 대체 글까지 본다")
                .hasSize(1);
        soft.assertAll();
    }

    // ── AI 입력 (F-051) ─────────────────────────────────────────

    @Test
    @DisplayName("TE-040 (F-051): 전체 소개, 다시 돌아온 소개, 레포 설명 요청의 시스템 프롬프트에 \"저장소\"라고 쓰는 규칙이 한 번씩 있다")
    void aiRequestsCarryTheStorageRule() throws Exception {
        runFourDays();
        LlmRequest full = onlyRequest(promptKey(FRESH));
        LlmRequest returned = onlyRequest(promptKey(BACK));
        runRepoInfoAndDescriptions();
        LlmRequest description = onlyRequest(describePromptOf(FRESH));

        assertThat(List.of(full.systemPrompt(), returned.systemPrompt(), description.systemPrompt()))
                .as("세 요청은 서로 다른 지침이다")
                .doesNotHaveDuplicates();
        assertThat(returned.userPrompt()).as("다시 돌아온 소개 요청").contains("- 마지막 소개일: " + FIRST);
        SoftAssertions soft = new SoftAssertions();
        for (String rule : STORAGE_RULE) {
            soft.assertThat(full.systemPrompt()).as("전체 소개").containsOnlyOnce(rule);
            soft.assertThat(returned.systemPrompt()).as("다시 돌아온 소개").containsOnlyOnce(rule);
            soft.assertThat(description.systemPrompt()).as("레포 설명").containsOnlyOnce(rule);
        }
        soft.assertAll();
    }

    // ── 찾기 (F-047) ───────────────────────────────────────────

    @Test
    @DisplayName("TE-040 (F-047): \"저장소\"로 찾으면 레포 설명에 \"저장소\"가 든 레포만 나오고 걸린 글이 강조된다")
    void searchFindsStorageInDescriptions() throws Exception {
        publishDay(FIRST, "find/summary", "find/paragraph", "find/none");
        givenDescription("find/summary", Description.of("저장소를 한눈에 비교하는 도구", DescriptionCategory.DEV_TOOLS));
        givenDescription(
                "find/paragraph",
                Description.of("백업 도구", DescriptionCategory.DEV_TOOLS).withWhat("여러 GitHub 저장소를 한 번에 내려받아요."));
        givenDescription("find/none", Description.of("그림 도구", DescriptionCategory.MEDIA));
        clock.set(FIRST, LocalTime.of(8, 30));
        assertThat(describeJob(FIRST).run().orElseThrow().created())
                .as("레포 설명 수")
                .isEqualTo(3);
        assertThat(open("/archive").rowNames())
                .as("찾기 전 목록")
                .containsExactlyInAnyOrder("find/summary", "find/paragraph", "find/none");

        Page found = Page.of(mvc.perform(MockMvcRequestBuilders.get("/archive").param("q", "저장소"))
                .andReturn());

        assertThat(found.rowNames()).containsExactlyInAnyOrder("find/summary", "find/paragraph");
        assertThat(Page.marks(found.row("find/summary").selectFirst(".repo-row__summary")))
                .containsExactly("저장소");
        assertThat(found.row("find/paragraph").select(".repo-row__hit").text())
                .startsWith("저장소 설명 ")
                .contains("여러 GitHub 저장소를 한 번에 내려받아요.");
        assertThat(Page.marks(found.row("find/paragraph").selectFirst(".repo-row__hit")))
                .containsExactly("저장소");
    }

    // ── 준비 ───────────────────────────────────────────────────

    /**
     * 12/1 처음 10개, 12/2 같은 탑10(새로 들어온 것 0개), 12/12 다른 탑10, 12/13에 전체 소개({@link #FRESH}), 짧은 소개
     * ({@link #FRESH_SHORT}), 바뀐 점이 있는 다시 돌아온 소개({@link #BACK}), 없는 것({@link #BACK_SAME}), 계속 있는 레포 6개.
     */
    private void runFourDays() {
        List<String> first = concat(List.of(BACK, BACK_SAME), names("old", "a", 8));
        days.runDay(FIRST, list(first));
        days.runDay(NO_NEW, list(first));
        List<String> before = names("keep", "k", 10);
        days.runDay(BEFORE, list(before));

        days.prepare(list(concat(List.of(FRESH, BACK, FRESH_SHORT, BACK_SAME), before.subList(0, 6))));
        github.givenFailure(FRESH_SHORT);
        github.givenRepo(BACK, RepoResponse.of(BACK).withReadme("# 다시\n\n브라우저 확장 지원\n"));
        llm.forPrompt(promptKey(BACK), Behavior.success(returnAnalysis("브라우저 확장을 들고 왔어요", "브라우저 확장이 생겼어요.", "readme")));
        days.run(MIXED);

        assertThat(days.introduction(MIXED, FRESH)).containsEntry("volume", "FULL");
        assertThat(days.introduction(MIXED, FRESH_SHORT)).containsEntry("volume", "SHORT");
        assertThat(days.introduction(MIXED, BACK))
                .containsEntry("entry_kind", "RETURNED")
                .containsEntry("analysis_status", "DONE");
        assertThat(days.introduction(MIXED, BACK_SAME)).containsEntry("entry_kind", "RETURNED");
        assertThat(days.introduction(MIXED, before.getFirst())).containsEntry("entry_kind", "STAYING");
    }

    /** 레포 정보(12/13의 {@link #FRESH}는 이미지도)를 받고 소개한 레포의 설명을 쓴다. 모두 같은 분류라 비슷한 레포가 있다. */
    private void runRepoInfoAndDescriptions() throws Exception {
        repoInfo.givenRepo(FRESH, FakeRepoInfoClient.Response.of(FRESH).withImage(IMAGE_URL));
        repoImages.givenImage(IMAGE_URL, 1280, 640);
        refreshRepoInfo();
        llm.reset();
        llm.defaultBehavior(Behavior.success(Description.of("코드를 살펴보는 도구", DescriptionCategory.DEV_TOOLS)
                .withFeatures(List.of("빠른 검사", "자동 고침", "설정 없음"))
                .json()));
        clock.set(MIXED, LocalTime.of(8, 30));
        assertThat(describeJob(FIRST).run().orElseThrow().created())
                .as("레포 설명 수")
                .isPositive();
    }

    private OutgoingMail welcomeMail() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/subscribe")
                        .param("email", READER)
                        .param("consent", "true"))
                .andReturn();
        assertThat(mailSender.sentTo(READER)).as("인증 메일").hasSize(1);
        Matcher token = MailLinks.VERIFY_URL.matcher(
                mailSender.sentTo(READER).getFirst().mail().text());
        assertThat(token.find()).as("인증 메일의 인증 주소").isTrue();
        mvc.perform(MockMvcRequestBuilders.post("/subscribe/verify").param("token", token.group(1)))
                .andReturn();
        assertThat(mailSender.sentTo(READER)).as("인증 메일과 환영 메일").hasSize(2);
        OutgoingMail welcome = mailSender.sentTo(READER).getLast().mail();
        assertThat(welcome.subject()).isEqualTo("[깃줍] 구독을 환영해요");
        return welcome;
    }

    private LlmRequest onlyRequest(String key) {
        List<LlmRequest> requests = llm.requests().stream()
                .filter(r -> r.userPrompt().contains(key))
                .toList();
        assertThat(requests).as("%s AI 요청", key.strip()).hasSize(1);
        return requests.getFirst();
    }

    // ── 확인 ───────────────────────────────────────────────────

    /** 보이는 글자에 {@code expected}와 "저장소"가 있고 "레포"가 없다. */
    private static void assertStorageOnly(SoftAssertions soft, String name, String html, String expected) {
        String visible = visibleText(html);
        soft.assertThat(visible).as(name).contains("저장소", expected);
        soft.assertThat(oldWords(visible)).as("%s의 \"레포\"", name).isEmpty();
    }

    private static List<String> oldWords(String text) {
        return OLD_WORD.matcher(text).results().map(r -> r.group()).toList();
    }

    /** 화면 글자, 제목, 설명, 대체 글, 입력 안내, 화면 낭독기 이름. 원문을 그대로 보여 주는 {@code <pre>} 안은 뺀다. */
    private static String visibleText(String html) {
        Document doc = Jsoup.parse(html);
        doc.select("pre").remove();
        List<String> texts = new ArrayList<>(List.of(doc.title(), doc.body().text()));
        texts.addAll(doc.select("meta[name=description]").eachAttr("content"));
        for (String attribute : List.of("alt", "placeholder", "aria-label", "title")) {
            texts.addAll(doc.select("[" + attribute + "]").eachAttr(attribute));
        }
        return String.join("\n", texts);
    }
}
