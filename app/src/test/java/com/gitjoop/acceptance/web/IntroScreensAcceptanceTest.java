package com.gitjoop.acceptance.web;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static com.gitjoop.acceptance.support.MultiDayRunner.returnAnalysis;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.design.DesignAcceptanceSupport;
import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.detail.GitHubRelease;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-025 소개 화면 새 배치와 쉬운 설명 두 문단 인수 테스트 (F-012, F-013, F-023, F-041, F-042, DEC-33, DEC-43, DEC-44, 04-ui-design.md §7.6·§7.7,
 * 02-architecture.md §6.3·§6.7).
 *
 * <p>가짜 AI 응답으로 하루 배치를 돌려 AI 출력 → 저장 → 메일·W9·W10까지 본다. 이미 다른 테스트가 보는 것은 여기서 다시 보지 않는다:
 *
 * <ul>
 *   <li>정기·환영 메일과 W9의 응원 얼굴은 1위에만, {@code 다시 왔어요} 태그, 계속 있는 레포가 1위인 날의 메일:
 *       {@code design/EntryFaceAcceptanceTest}</li>
 *   <li>자세한 분석 안쪽(목차·소제목·흐름)과 이전 줄글: {@code detail/DetailScreenAcceptanceTest}</li>
 * </ul>
 */
@DisplayName("F-012·F-013 소개 화면 새 배치")
class IntroScreensAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_2 = LocalDate.of(2026, 12, 2);
    private static final LocalDate DEC_3 = LocalDate.of(2026, 12, 3);
    private static final LocalDate DEC_8 = LocalDate.of(2026, 12, 8);
    private static final LocalDate DEC_9 = LocalDate.of(2026, 12, 9);

    private static final String WELCOME_READER = "intro-welcome@example.com";
    private static final String SHORT_NOTICE = "오늘은 소개 글을 준비하지 못해 순위만 알려 드려요.";

    private static final String TOP = "fresh/top";
    private static final String BACK = "back/again";
    private static final String NO_LABEL = "fresh/nolabel";
    private static final String AI_FAILED = "fresh/failed";
    private static final List<String> STAYS = names("stay", "s", 10);

    /** 12/9 탑10: 1·3·5·8위만 새로 들어온 레포다. */
    private static final List<String> NEW_FORMAT_TOP = List.of(
            TOP,
            STAYS.get(0),
            BACK,
            STAYS.get(1),
            NO_LABEL,
            STAYS.get(2),
            STAYS.get(3),
            AI_FAILED,
            STAYS.get(4),
            STAYS.get(5));

    /** 12/9 언어. 첫 화면에서 언어 점이 있는 4~10위에도 같은 언어가 있다. */
    private static final Map<String, String> LANGUAGES =
            Map.of(TOP, "Python", BACK, "Rust", STAYS.get(1), "Rust", STAYS.get(2), "Python");

    private static final Story TOP_STORY = new Story(
            "녹음만 하면 할 일을 정리해 줘요",
            "회의 할 일 정리 도구",
            "회의 녹음에서 할 일을 뽑는 도구예요.",
            "회의가 끝날 때마다 누가 무엇을 하기로 했는지 다시 듣고 있다면 이 도구가 대신해 줘요.",
            "녹음 파일을 넣으면 말한 사람을 나눠 글로 옮겨요. 할 일과 마감일만 따로 모아 목록으로 만들어요. 목록은 캘린더와 메신저로 보낼 수 있어요. 한국어와 영어가 섞인 회의도 알아들어요.",
            "한국어 회의를 알아듣는 새 버전이 나왔어요.",
            "소리를 글로 바꾼 뒤 할 일만 골라내요.");

    private static final Story BACK_STORY = new Story(
            "처음 주웠을 때의 전체 소개 제목",
            "말로 만드는 영상 편집기",
            "말로 설명하면 영상을 고쳐 주는 편집기예요.",
            "영상 편집 프로그램을 배울 시간이 없을 때 말로 부탁하면 돼요.",
            "자막을 넣거나 조용한 부분을 잘라 낼 수 있어요. 고친 영상은 다시 손볼 수 있어요.",
            "자막 기능이 들어간 첫 버전이 나왔어요.",
            "부탁한 말을 편집 순서로 바꿔 실행해요.");

    private static final String BACK_HOOK = "이제 자막을 여러 언어로 만들어요";
    private static final String BACK_REASON = "마지막 소개 뒤 여러 언어 자막이 생겼어요.";
    private static final String NO_LABEL_EASY = "목차 이름을 받지 못한 레포의 쉬운 설명이에요.";

    /** 전체 소개 하나의 AI 응답 글. 쉬운 설명은 두 문단이다. */
    private record Story(
            String hook, String label, String oneLiner, String easy1, String easy2, String reason, String detail) {

        String json(String evidenceId) {
            return analysis(hook, "\"" + label + "\"", oneLiner, easy1 + "\\n\\n" + easy2, reason, evidenceId, detail);
        }
    }

    // ── 1. 새 형식인 날 ─────────────────────────────────────────

    @Test
    @DisplayName("TE-025 기준1 (F-023, DEC-43): 하루 배치의 전체 소개 AI 요청에 쉬운 설명 두 문단과 목차 이름 규칙이 있다")
    void fullIntroRequestAsksForTwoParagraphsAndLabel() {
        publishNewFormatDay();

        List<LlmRequest> requests = llm.requests().stream()
                .filter(r -> r.userPrompt().contains(promptKey(TOP)))
                .toList();
        assertThat(requests).as("12/9 %s AI 요청", TOP).hasSize(1);
        LlmRequest request = requests.getFirst();
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(request.systemPrompt())
                .as("지침")
                .contains(
                        "빈 줄 하나로 나눈 두 문단으로 써.",
                        "나누되 줄이지 마. 두 문단에 맞추려고 기능이나 예시를 빼지 마.",
                        "- label: 웹 목차에 쓰는 짧은 이름. 명사로 끝나고, 띄어쓰기를 포함해 25자 이하.");
        soft.assertThat(request.jsonSchema())
                .as("출력 형식")
                .contains(
                        "\"label\": {\"type\": \"string\"",
                        "\"required\": [\"hook\", \"label\", \"oneLiner\", \"easyExplanation\"");
        soft.assertAll();
    }

    @Test
    @DisplayName(
            "TE-025 기준1 (F-012, DEC-43): W9 목차는 새로 들어온 4개뿐이고 1위는 AI의 label, 3위는 직전 전체 소개의 label, 5·8위는 owner/name이며 링크가 그 항목으로 간다")
    void contentsListsOnlyNewReposAndLinksToEach() throws Exception {
        publishNewFormatDay();

        Document day = openDay(DEC_9);

        assertThat(contentsOf(day))
                .as("목차: 순위 이름 주소")
                .containsExactly(
                        "1 | " + TOP_STORY.label() + " | #fresh--top",
                        "3 | " + BACK_STORY.label() + " | #back--again",
                        "5 | " + NO_LABEL + " | #fresh--nolabel",
                        "8 | " + AI_FAILED + " | #fresh--failed");
        SoftAssertions soft = new SoftAssertions();
        List<String> repos = List.of(TOP, BACK, NO_LABEL, AI_FAILED);
        List<String> hrefs = day.select("nav.digest-contents a").eachAttr("href");
        for (int i = 0; i < repos.size(); i++) {
            Elements target = day.select("[id=" + hrefs.get(i).substring(1) + "]");
            soft.assertThat(target).as("%s 자리", hrefs.get(i)).hasSize(1);
            soft.assertThat(target.select(".repo-link").eachText())
                    .as("%s 자리의 레포", hrefs.get(i))
                    .containsExactly(repos.get(i));
        }
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-025 기준1 (F-012, DEC-43): W9의 1위 쉬운 설명은 AI 응답 그대로 두 문단이고, 짧은 소개 안내는 8위에만 있다")
    void easyExplanationKeepsBothParagraphsAndNoticeIsOnlyOnShortIntro() throws Exception {
        publishNewFormatDay();

        Document day = openDay(DEC_9);

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(item(day, TOP).select(".intro-easy p").eachText())
                .as("1위 쉬운 설명")
                .containsExactly(TOP_STORY.easy1(), TOP_STORY.easy2());
        soft.assertThat(day.select("li.rank-item").stream()
                        .filter(li -> li.text().contains(SHORT_NOTICE))
                        .map(Element::id)
                        .toList())
                .as("짧은 소개 안내가 있는 항목")
                .containsExactly("fresh--failed");
        soft.assertThat(day.select("main p:contains(" + SHORT_NOTICE + ")"))
                .as("화면 전체의 짧은 소개 안내")
                .hasSize(1);
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-025 기준1 (DEC-43, F-042): 정기·환영 메일의 HTML·텍스트에 목차 이름, 쉬운 설명, 짧은 소개 안내가 없고 한 줄 소개는 있다")
    void mailsHaveOneLinerButNoWebOnlyText() throws Exception {
        publishNewFormatDay();
        subscribeAndVerify(WELCOME_READER);
        String web = openDay(DEC_9).text();
        List<String> webOnly = List.of(
                TOP_STORY.label(),
                BACK_STORY.label(),
                TOP_STORY.easy1(),
                TOP_STORY.easy2(),
                NO_LABEL_EASY,
                "쉽게 설명하면",
                SHORT_NOTICE);
        assertThat(web).as("대조군: 같은 날 W9에는 모두 있다").contains(webOnly);

        Map<String, OutgoingMail> mails = new LinkedHashMap<>();
        mails.put("정기 메일", dailyMailOn(DEC_9));
        mails.put("환영 메일", welcomeMail(WELCOME_READER));
        SoftAssertions soft = new SoftAssertions();
        mails.forEach((name, mail) -> {
            for (String body : List.of(mail.html(), mail.text())) {
                String where = name + (body.equals(mail.html()) ? " HTML" : " 텍스트");
                for (String text : webOnly) {
                    soft.assertThat(body).as("%s의 웹 전용 글", where).doesNotContain(text);
                }
                soft.assertThat(body)
                        .as("%s의 레포와 한 줄 소개", where)
                        .contains(NEW_FORMAT_TOP)
                        .contains(TOP_STORY.oneLiner(), BACK_STORY.oneLiner(), oneLinerOf(NO_LABEL));
            }
        });
        soft.assertAll();
    }

    // ── 2. 이전 형식인 날 ───────────────────────────────────────

    @Test
    @DisplayName(
            "TE-025 기준2 (DEC-43, F-038): label이 없고 쉬운 설명이 한 문단인 날도 W9·W10이 열리고 저장된 글 그대로이며, 다시 분석한 레포만 새 label과 두 문단으로 바뀐다")
    void oldFormatDayIsShownAsStoredUntilReanalyzed() throws Exception {
        List<String> top = names("old", "o", 10);
        String target = top.get(1);
        String oldHook = "어제 8위에서 단숨에 2위로 올라온 신인";
        String oldEasy = "나누지 않고 저장한 쉬운 설명이에요. 문장이 여러 개여도 한 문단이에요.";
        data.activeSubscriber(SUBSCRIBER);
        runDay(
                DEC_1,
                list(top),
                () -> llm.forPrompt(
                        promptKey(target),
                        Behavior.success(analysis(oldHook, "null", "한 줄 소개", oldEasy, "이유", null, "자세한 설명"))));
        assertThat(jdbc.queryForObject("select count(*) from introduction where label is null", Integer.class))
                .as("준비: label 없이 저장된 소개")
                .isEqualTo(10);

        Document day = openDay(DEC_1);
        Document repo = openRepo(target);
        SoftAssertions before = new SoftAssertions();
        before.assertThat(contentsLabels(day)).as("W9 목차 이름").containsExactlyElementsOf(top);
        before.assertThat(item(day, target).select(".intro-easy p").eachText())
                .as("W9 쉬운 설명")
                .containsExactly(oldEasy);
        before.assertThat(repo.select("h1").eachText()).as("W10 큰 제목").containsExactly(oldHook);
        before.assertThat(repo.select(".intro-easy p").eachText())
                .as("W10 쉬운 설명")
                .containsExactly(oldEasy);
        before.assertAll();

        llm.forPrompt(promptKey(target), Behavior.success(TOP_STORY.json(null)));
        MvcResult reanalyzed = postOnAdminPort("/admin/runs/" + DEC_1 + "/repos/" + target + "/reanalyze");
        assertThat(reanalyzed.getResponse().getRedirectedUrl()).as("다시 분석 결과").contains("notice=REANALYZED");

        Document dayAfter = openDay(DEC_1);
        Document repoAfter = openRepo(target);
        List<String> labelsAfter = new ArrayList<>(top);
        labelsAfter.set(1, TOP_STORY.label());
        SoftAssertions after = new SoftAssertions();
        after.assertThat(contentsLabels(dayAfter)).as("다시 분석 뒤 W9 목차 이름").containsExactlyElementsOf(labelsAfter);
        after.assertThat(item(dayAfter, target).select(".intro-easy p").eachText())
                .as("다시 분석 뒤 W9 쉬운 설명")
                .containsExactly(TOP_STORY.easy1(), TOP_STORY.easy2());
        after.assertThat(repoAfter.select("h1").eachText())
                .as("다시 분석 뒤 W10 큰 제목")
                .containsExactly(TOP_STORY.hook());
        after.assertThat(repoAfter.select(".intro-easy p").eachText())
                .as("다시 분석 뒤 W10 쉬운 설명")
                .containsExactly(TOP_STORY.easy1(), TOP_STORY.easy2());
        after.assertAll();
    }

    // ── 3. 새로 들어온 레포가 1개인 날, 계속 있는 레포가 1위인 날 ──────────

    @Test
    @DisplayName("TE-025 기준3 (F-012, DEC-33): 새로 들어온 레포가 1개인 날 W9에 목차가 없고, 계속 있는 레포가 1위인 날 W9의 레포 항목에 얼굴이 없다")
    void oneNewRepoHasNoContentsAndStayingLeadHasNoFace() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        List<String> base = names("base", "b", 10);
        runDay(DEC_1, list(base));
        List<String> oneNew = new ArrayList<>(base);
        oneNew.set(0, "one/new");
        runDay(DEC_2, list(oneNew));
        List<String> stayFirst = new ArrayList<>(oneNew);
        stayFirst.set(1, "later/two");
        stayFirst.set(4, "later/five");
        runDay(DEC_3, list(stayFirst));
        assertThat(introductionOn(DEC_3, "one/new")).as("12/3 1위 준비").containsEntry("entry_kind", "STAYING");

        Document oneNewDay = openDay(DEC_2);
        Document stayFirstDay = openDay(DEC_3);

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(newItemIds(oneNewDay)).as("12/2 새로 들어온 레포").containsExactly("one--new");
        soft.assertThat(oneNewDay.select(".digest-contents")).as("12/2 목차").isEmpty();
        soft.assertThat(oneNewDay.select("main :containsOwn(한눈에 보기)"))
                .as("12/2 목차 제목")
                .isEmpty();
        soft.assertThat(oneNewDay.select("li.rank-item img").eachAttr("alt"))
                .as("대조군: 새로 들어온 레포가 1위인 12/2에는 1위에 응원 얼굴이 있다")
                .containsExactly("오늘의 1위");

        soft.assertThat(newItemIds(stayFirstDay)).as("12/3 새로 들어온 레포").containsExactly("later--two", "later--five");
        soft.assertThat(stayFirstDay.select("li.rank-item")).as("12/3 레포 항목").hasSize(10);
        soft.assertThat(stayFirstDay.select("li.rank-item img, main img[src*=mole-]"))
                .as("12/3 레포 항목의 얼굴")
                .isEmpty();
        soft.assertAll();
    }

    // ── 4. W10 레포 상세 ────────────────────────────────────────

    @Test
    @DisplayName("TE-025 기준4 (F-013, DEC-43): 다시 돌아온 소개가 더 최근이어도 W10의 글과 안내·그날 링크는 가장 최근 전체 소개의 것이다")
    void repoPageShowsLatestFullIntroNotTheReturn() throws Exception {
        publishNewFormatDay();

        Document repo = openRepo(BACK);

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(repo.select("h1").eachText()).as("큰 제목").containsExactly(BACK_STORY.hook());
        soft.assertThat(repo.select(".repo-head__name").eachText())
                .as("큰 제목 위 이름")
                .containsExactly(BACK);
        soft.assertThat(repo.select(".intro-easy p").eachText())
                .as("쉬운 설명")
                .containsExactly(BACK_STORY.easy1(), BACK_STORY.easy2());
        soft.assertThat(repo.select(".repo-latest .intro-reason p:not(.muted)").eachText())
                .as("왜 주목받나요?")
                .containsExactly(BACK_STORY.reason());
        soft.assertThat(repo.select(".repo-latest details.intro-detail .detail-section p")
                        .eachText())
                .as("자세한 분석")
                .containsExactly(BACK_STORY.detail());
        soft.assertThat(repo.select(".repo-latest__note").text())
                .as("안내")
                .isEqualTo("12월 1일 2위로 소개할 때 쓴 글이라 지금과 다를 수 있어요. 그날 소개 보기");
        soft.assertThat(repo.select(".repo-latest__note a").eachAttr("href"))
                .as("안내의 그날 소개 보기")
                .containsExactly("/archive/2026-12-01#back--again");
        soft.assertThat(repo.select("main").text()).as("다시 돌아온 날의 글은 이 화면에 없다").doesNotContain(BACK_HOOK, BACK_REASON);
        soft.assertAll();
        assertThat(item(openDay(DEC_1), BACK).text()).as("그날 링크가 가리키는 항목").contains(BACK_STORY.hook());
        assertThat(item(openDay(DEC_9), BACK).text()).as("대조군: 돌아온 날 W9의 글").contains(BACK_HOOK, BACK_REASON);
    }

    @Test
    @DisplayName("TE-025 기준4 (F-013, DEC-33): W10 소개 기록에는 처음 소개한 날과 다시 돌아온 날이 모두 표정과 함께 최신순으로 있다")
    void introLogHasBothDaysWithFaces() throws Exception {
        publishNewFormatDay();

        Document repo = openRepo(BACK);

        assertThat(repo.select(".intro-log__row").stream()
                        .map(row -> String.join(
                                " | ",
                                row.select(".intro-log__head").text(),
                                row.select("img").attr("src"),
                                row.select("img").attr("alt"),
                                row.select(".intro-log__line").text(),
                                row.select(".intro-log__day").attr("href")))
                        .toList())
                .containsExactly(
                        "2026년 12월 9일 3위 | /brand/svg/mole-08-relieved.svg | 다시 돌아온 레포 | "
                                + "12/1 이후 처음으로 탑10에 돌아왔어요. | /archive/2026-12-09#back--again",
                        "2026년 12월 1일 2위 | /brand/svg/mole-03-surprised.svg | 처음 들어온 레포 | " + BACK_STORY.reason()
                                + " | /archive/2026-12-01#back--again");
    }

    @Test
    @DisplayName("TE-025 기준4 (F-013, DEC-44): W10의 언어 점은 첫 화면의 같은 언어와 클래스가 같다")
    void languageDotMatchesHome() throws Exception {
        publishNewFormatDay();

        Map<String, String> home = new LinkedHashMap<>();
        for (Element repo : open("/").doc().select(".home-more li")) {
            home.put(
                    repo.select(".home-repo__name").text(),
                    repo.select(".lang-dot").attr("class"));
        }
        Elements rust = openRepo(BACK).select(".repo-head__meta .repo-meta__item:has(.lang-dot)");
        Elements python = openRepo(TOP).select(".repo-head__meta .repo-meta__item:has(.lang-dot)");

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(rust.eachText()).as("W10 언어").containsExactly("Rust");
        soft.assertThat(rust.select(".lang-dot").attr("class"))
                .as("Rust 점")
                .isNotEmpty()
                .isEqualTo(home.get(STAYS.get(1)));
        soft.assertThat(python.eachText()).as("W10 언어").containsExactly("Python");
        soft.assertThat(python.select(".lang-dot").attr("class"))
                .as("Python 점")
                .isNotEmpty()
                .isEqualTo(home.get(STAYS.get(2)))
                .isNotEqualTo(rust.select(".lang-dot").attr("class"));
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-025 기준4 (F-013): 짧은 소개만 있는 레포의 W10은 큰 제목이 owner/name이고 쉽게 설명하면·왜 주목받나요?·자세한 분석이 없다")
    void shortOnlyRepoPageHasNameAsTitle() throws Exception {
        publishNewFormatDay();

        Document repo = openRepo(AI_FAILED);

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(repo.select("h1").eachText()).as("큰 제목").containsExactly(AI_FAILED);
        soft.assertThat(repo.select(".repo-head__name")).as("큰 제목 위 이름").isEmpty();
        soft.assertThat(repo.select("main h2").eachText()).as("맨 앞 구역").startsWith("레포 정보", "깃줍 소개 기록");
        soft.assertThat(repo.select("main").text()).as("전체 소개에만 있는 글").doesNotContain("쉽게 설명하면", "왜 주목받나요?", "자세한 분석");
        soft.assertThat(repo.select(".intro-easy, .intro-reason, .repo-latest, details"))
                .as("전체 소개에만 있는 요소")
                .isEmpty();
        soft.assertThat(repo.select(".intro-log__line").eachText()).as("소개 기록").containsExactly("짧은 소개만 보낸 날");
        soft.assertAll();
    }

    // ── 준비 ───────────────────────────────────────────────────

    /**
     * 12/1 {@link #BACK}을 2위로 전체 소개하고, 12/8에는 탑10에서 빠졌다가, 12/9 README가 바뀌어 3위로 돌아온다. 12/9 1위는 두 문단과 근거 있는
     * 이유, 5위는 {@code label}이 {@code null}인 응답, 8위는 AI 실패다.
     */
    private void publishNewFormatDay() {
        data.activeSubscriber(SUBSCRIBER);
        List<String> first = new ArrayList<>(names("gone", "g", 10));
        first.set(1, BACK);
        runDay(DEC_1, list(first), () -> {
            github.givenRepo(BACK, RepoResponse.of(BACK).withReleases(List.of(release("v1.0.0", "2026-11-30"))));
            llm.forPrompt(promptKey(BACK), Behavior.success(BACK_STORY.json("release:v1.0.0")));
        });
        runDay(DEC_8, list(STAYS));
        runDay(DEC_9, withLanguages(list(NEW_FORMAT_TOP)), () -> {
            github.givenRepo(TOP, RepoResponse.of(TOP).withReleases(List.of(release("v2.0.0", "2026-12-08"))));
            llm.forPrompt(promptKey(TOP), Behavior.success(TOP_STORY.json("release:v2.0.0")));
            github.givenRepo(BACK, RepoResponse.of(BACK).withReadme("# 다시\n\n여러 언어 자막\n"));
            llm.forPrompt(promptKey(BACK), Behavior.success(returnAnalysis(BACK_HOOK, BACK_REASON, "readme")));
            llm.forPrompt(
                    promptKey(NO_LABEL),
                    Behavior.success(analysis(
                            hookOf(NO_LABEL),
                            "null",
                            oneLinerOf(NO_LABEL),
                            NO_LABEL_EASY,
                            "근거 없는 이유",
                            null,
                            "자세한 설명")));
            llm.forPrompt(promptKey(AI_FAILED), Behavior.failure());
        });

        assertIntro(DEC_1, BACK, "FIRST", "FULL");
        assertIntro(DEC_9, TOP, "FIRST", "FULL");
        assertIntro(DEC_9, BACK, "RETURNED", "RETURN");
        assertIntro(DEC_9, NO_LABEL, "FIRST", "FULL");
        assertIntro(DEC_9, AI_FAILED, "FIRST", "SHORT");
        for (String stay : STAYS.subList(0, 6)) {
            assertIntro(DEC_9, stay, "STAYING", "LINE");
        }
    }

    private void assertIntro(LocalDate date, String repo, String kind, String volume) {
        assertThat(introductionOn(date, repo))
                .as("%s %s 준비: 구분·분량", date, repo)
                .containsEntry("entry_kind", kind)
                .containsEntry("volume", volume);
    }

    private static List<TrendingItem> withLanguages(List<TrendingItem> items) {
        return items.stream()
                .map(i -> new TrendingItem(
                        i.rank(),
                        i.fullName(),
                        i.description(),
                        LANGUAGES.getOrDefault(i.fullName(), i.language()),
                        i.totalStars(),
                        i.todayStars()))
                .toList();
    }

    private static GitHubRelease release(String tag, String date) {
        return new GitHubRelease(
                tag,
                tag,
                "릴리스 노트",
                "https://github.com/example/releases/tag/" + tag,
                Instant.parse(date + "T00:00:00Z"),
                false,
                false);
    }

    private static String oneLinerOf(String fullName) {
        return fullName + " 한 줄 소개";
    }

    /** 전체 소개 AI 응답. {@code labelJson}은 따옴표까지 쓴 JSON 값이거나 {@code null} 글자다. */
    private static String analysis(
            String hook,
            String labelJson,
            String oneLiner,
            String easy,
            String reason,
            @Nullable String evidenceId,
            String detail) {
        return """
                {"hook":"%s","label":%s,"oneLiner":"%s","easyExplanation":"%s","reason":"%s","evidenceIds":[%s],\
                "detail":{"overview":{"paragraphs":["%s"],"flow":null},"sections":[],"recentChanges":null,"notes":null}}""".formatted(
                hook, labelJson, oneLiner, easy, reason, evidenceId == null ? "" : "\"" + evidenceId + "\"", detail);
    }

    // ── 화면 ───────────────────────────────────────────────────

    private Document openDay(LocalDate date) throws Exception {
        return openOk("/archive/" + date);
    }

    private Document openRepo(String fullName) throws Exception {
        return openOk("/repos/" + fullName);
    }

    private Document openOk(String path) throws Exception {
        Page page = open(path);
        assertThat(page.status()).as("%s 상태", path).isEqualTo(200);
        return page.doc();
    }

    private static List<String> contentsOf(Document day) {
        return day.select("nav.digest-contents li a").stream()
                .map(a -> String.join(
                        " | ",
                        a.select(".digest-contents__rank").text(),
                        a.select(".digest-contents__label").text(),
                        a.attr("href")))
                .toList();
    }

    private static List<String> contentsLabels(Document day) {
        return day.select("nav.digest-contents .digest-contents__label").eachText();
    }

    private static List<String> newItemIds(Document day) {
        return day.select(".digest__new li.rank-item").eachAttr("id");
    }

    private static Element item(Document day, String fullName) {
        Element item = day.getElementById(fullName.replace("/", "--"));
        assertThat(item).as("W9 %s 항목", fullName).isNotNull();
        return item;
    }
}
