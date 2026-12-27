package com.gitjoop.acceptance.detail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.TestData;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.detail.DetailStep;
import com.gitjoop.batch.detail.GitHubRelease;
import com.gitjoop.batch.select.SelectStep;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.DetailDocJson;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.mail.send.OutgoingMail;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-013 자세한 분석 새 형식(F-040, F-041, F-038, DEC-2) 인수 테스트 공용 도우미.
 *
 * <p>하루는 실제 단계(수집 → 선별 → 상세 수집 → AI 분석 → 메일 준비 → 발송)를 직접 불러 만든다. 상태 전이는 스케줄러 몫이라
 * 발송 뒤 그날을 공개 상태({@code SENT})로 둔다(02-architecture.md §2.3). AI는 가짜 {@code LlmClient}, GitHub는 가짜
 * {@code GitHubClient}다.
 *
 * <p>화면은 {@code MockMvc}로 렌더링된 HTML을 jsoup으로 읽는다. 새 형식 카드는 안에 {@code section.detail-section}이 있어
 * {@code WebAcceptanceSupport.Page.block}(첫 {@code </section>}에서 자름)을 쓰지 않고, {@code id}가 카드 앵커인 요소를 고른다.
 */
abstract class DetailFormatAcceptanceSupport extends AcceptanceTest {

    /** 첫 상세 수집을 하는 날. */
    static final LocalDate D1 = LocalDate.of(2026, 11, 24);

    /** 직전 상세 수집 기록이 있는 날. 화면·메일은 이날을 본다. */
    static final LocalDate D2 = LocalDate.of(2026, 11, 25);

    static final String SUBSCRIBER = "reader@example.com";

    static final String FIRST_HEADING = "어떤 프로젝트인가요";
    static final String MIDDLE_WITH_FLOW = "봇에게 일을 맡겨요";
    static final String MIDDLE_PLAIN = "실행 기록을 남겨요";
    static final String RECENT_HEADING = "최근에 바뀐 점";
    static final String WHO_HEADING = "누구에게 맞나요";
    static final String NOTES_HEADING = "알아 둘 점";

    /** 문단 글의 표식. 메일 어디에도 나오면 안 된다 (DEC-2). */
    static final String OVERVIEW_TEXT = "개요문단표식";

    static final String MIDDLE_TEXT = "가운데문단표식";
    static final String RECENT_TEXT = "최근변화문단표식";
    static final String WHO_TEXT = "누구에게문단표식";
    static final String NOTES_TEXT = "알아둘점문단표식";

    /** 꾸밈이 든 문단: 굵게, 명령어, HTML 태그 글자. */
    static final String BOLD = "Strata";

    static final String CODE = "pip install strata";
    static final String IMG_TAG = "<img src=x onerror=alert(1)>";

    /** 흐름 단계 이름 (가운데 첫 소제목에 3단계). */
    static final List<String> FLOW_STEPS = List.of("설치", "설정", "실행");

    /** 새 형식 AI 응답. 가운데 2개(첫 번째에 흐름), 최근에 바뀐 점·누구에게 맞나요·알아 둘 점이 모두 있다. */
    static final String RICH_RESPONSE = """
            {"hook":"새 형식 hook","oneLiner":"한 줄 소개","easyExplanation":"쉬운 설명","reason":null,"detail":{
              "overview":["%s **%s**는 `%s`로 설치해요.","%s 문단 속 %s 글자"],
              "sections":[
               {"title":"%s","blocks":[
                {"type":"paragraph","text":"%s 첫째"},
                {"type":"flow","steps":[{"name":"%s","description":"`%s` 실행"},{"name":"%s","description":"설정 파일을 고쳐요"},
                        {"name":"%s","description":"**v2** 로 실행해요"}]}]},
               {"title":"%s","blocks":[{"type":"paragraph","text":"%s 둘째"}]}],
              "extras":[],
              "recentChanges":[{"version":"v2.0.0","date":"2026-11-24","items":["%s"]}],
              "who":["%s"],
              "notes":["%s"]}}
            """.formatted(
                    OVERVIEW_TEXT,
                    BOLD,
                    CODE,
                    OVERVIEW_TEXT,
                    IMG_TAG,
                    MIDDLE_WITH_FLOW,
                    MIDDLE_TEXT,
                    FLOW_STEPS.get(0),
                    CODE,
                    FLOW_STEPS.get(1),
                    FLOW_STEPS.get(2),
                    MIDDLE_PLAIN,
                    MIDDLE_TEXT,
                    RECENT_TEXT,
                    WHO_TEXT,
                    NOTES_TEXT);

    @Autowired
    CollectStep collectStep;

    @Autowired
    SelectStep selectStep;

    @Autowired
    DetailStep detailStep;

    @Autowired
    AnalyzeStep analyzeStep;

    @Autowired
    PrepareStep prepareStep;

    @Autowired
    SendStep sendStep;

    // ── 레포 이름 ──────────────────────────────────────────────

    static String repo(int rank) {
        return TrendingFixtures.item(rank).fullName();
    }

    /** W9 카드·W10 소개 카드의 앵커 ({@code owner--name}). */
    static String anchorOf(int rank) {
        return repo(rank).replace("/", "--");
    }

    /** 사용자 프롬프트에서 그 레포를 정확히 가리키는 줄. */
    static String promptKey(int rank) {
        return "- 이름: " + repo(rank) + "\n";
    }

    static GitHubRelease release(String tag, Instant publishedAt) {
        return new GitHubRelease(
                tag, tag, "릴리스 노트 " + tag, "https://github.com/x/y/releases/tag/" + tag, publishedAt, false, false);
    }

    // ── 하루 배치 ──────────────────────────────────────────────

    /** 탑10 레포마다 가짜 GitHub 기본 응답(README 있음, CHANGELOG·릴리스 없음)을 정한다. */
    void givenDefaultRepos() {
        for (int rank = 1; rank <= 10; rank++) {
            github.givenRepo(repo(rank), RepoResponse.of(repo(rank)));
        }
    }

    /** 그날 05:00 수집·선별 → 상세 수집 → AI 분석. GitHub 응답은 부르기 전에 정해 둔다. */
    long collectToAnalyze(LocalDate date) {
        return collectToAnalyze(date, TrendingFixtures.normal());
    }

    /**
     * 앞선 날을 {@link #repo}와 겹치지 않는 탑10({@code earlier{n}/repo{n}})으로 돌린다. 겹치면 다음 날 그 레포가 계속 있는 레포
     * 한 줄(AI 분석 없음)이 되므로, 다음 날 탑10이 모두 처음 들어온 레포로 전체 소개되게 한다(BE-079).
     */
    long collectEarlierDayToAnalyze(LocalDate date) {
        List<TrendingItem> items = TrendingFixtures.items(TrendingFixtures.NORMAL_SIZE, "earlier");
        items.stream().filter(i -> i.rank() <= 10).forEach(i -> github.givenRepo(i.fullName()));
        return collectToAnalyze(date, items);
    }

    /**
     * 그날 실행에 {@link #repo}(rank)의 성공한 상세 수집 기록(가짜 GitHub 기본 README)을 직접 넣는다. 그 레포가 그날 탑10이 아니어도
     * 다음 날 "직전 상세 수집"이 있게 하려고 쓴다.
     */
    void previousDetail(long runId, int rank) {
        long repoId = Objects.requireNonNull(data.repo(repo(rank), D1).getId());
        jdbc.update(
                "insert into repo_detail_snapshot (repo_id, run_id, scope, success, readme, fetched_at)"
                        + " values (?, ?, 'FULL', true, ?, ?)",
                repoId,
                runId,
                RepoResponse.of(repo(rank)).readme(),
                Timestamp.from(clock.instant()));
    }

    long collectToAnalyze(LocalDate date, List<TrendingItem> items) {
        trending.respondWith(items);
        clock.set(date, TestData.COLLECT_TIME);
        long runId = data.run(date, DailyRunStatus.COLLECTING).getId();
        assertThat(collectStep.run(runId)).as("%s 수집", date).isEqualTo(CollectStep.Result.SUCCESS);
        selectStep.run(runId);
        detailStep.run(runId);
        analyzeStep.run(runId);
        return runId;
    }

    /** 미리보기를 끈 날로 메일 준비·발송을 돌리고, 그날을 공개(SENT)로 둔다. 구독자에게 간 정기 메일 1통을 돌려준다. */
    OutgoingMail sendAndPublish(long runId) {
        data.activeSubscriber(SUBSCRIBER);
        jdbc.update("update daily_run set preview = false where id = ?", runId);
        prepareStep.run(runId);
        assertThat(sendStep.run(runId).sent()).as("정기 메일 발송 수").isEqualTo(1);
        jdbc.update("update daily_run set status = ? where id = ?", DailyRunStatus.SENT.name(), runId);
        List<SentMail> mails = mailSender.sentTo(SUBSCRIBER);
        assertThat(mails).as("구독자에게 간 정기 메일").hasSize(1);
        return mails.getFirst().mail();
    }

    // ── DB ────────────────────────────────────────────────────

    /** 그날 그 레포 소개 행의 칸 하나. */
    Object introColumn(long runId, int rank, String column) {
        return jdbc.queryForObject("""
                select i.%s from introduction i join repository r on r.id = i.repo_id
                where i.run_id = ? and r.full_name = ?""".formatted(column), Object.class, runId, repo(rank));
    }

    /** 저장된 {@code detail_doc}의 소제목 이름 (저장 순서). 읽을 수 없으면 실패한다. */
    List<String> savedHeadings(long runId, int rank) {
        String json = (String) introColumn(runId, rank, "detail_doc");
        DetailDoc doc = DetailDocJson.read(json)
                .orElseThrow(() -> new AssertionError(repo(rank) + "의 detail_doc을 읽을 수 없음: " + json));
        return doc.sections().stream().map(DetailDoc.Section::title).toList();
    }

    // ── 화면 ──────────────────────────────────────────────────

    /** 공개 화면 GET. 200이어야 한다. 렌더링된 HTML 문자열을 돌려준다. */
    String html(String path) throws Exception {
        MvcResult result = mvc.perform(get(path)).andReturn();
        assertThat(result.getResponse().getStatus()).as("%s 응답 코드", path).isEqualTo(200);
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** 공개 화면 GET을 jsoup 문서로. */
    Document page(String path) throws Exception {
        return Jsoup.parse(html(path));
    }

    /** {@code id}가 카드 앵커({@code owner--name})인 요소. 없으면 실패한다. */
    static Element card(Document page, int rank) {
        Element card = page.getElementById(anchorOf(rank));
        assertThat(card).as("id=%s 카드가 있다", anchorOf(rank)).isNotNull();
        return card;
    }

    // ── 관리 페이지 ─────────────────────────────────────────────

    /**
     * 관리 화면의 "다시 분석" 버튼(POST). 관리 포트·{@code Host}·같은 {@code Origin}으로 보낸다(AcceptanceTest 도우미,
     * gitjoop-docs#108). 303 이동 주소를 돌려준다.
     */
    String reanalyze(LocalDate date, int rank) throws Exception {
        MvcResult result = postOnAdminPort("/admin/runs/" + date + "/repos/" + repo(rank) + "/reanalyze");
        assertThat(result.getResponse().getStatus()).as("다시 분석 POST는 303").isEqualTo(303);
        return result.getResponse().getHeader(HttpHeaders.LOCATION);
    }
}
