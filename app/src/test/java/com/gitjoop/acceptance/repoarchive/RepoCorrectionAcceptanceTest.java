package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.describe.DescribeJob;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Stream;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** BE-153 수용 기준: 관리 페이지 A7에서 고친 분류·한 문장 설명이 화면·메일에 쓰이고 AI에 넘기는 글은 그대로다 (02 §4.9). */
class RepoCorrectionAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 11, 20);
    private static final LocalDate DAY_2 = LocalDate.of(2026, 11, 21);
    private static final LocalTime JOB_TIME = LocalTime.of(8, 30);
    private static final String REPO = "pdf/kit";
    private static final String PEER = "photo/peer";
    private static final String URL = "/admin/repos/" + REPO + "/correction";
    private static final String HTML = "<img src=x onerror=alert(1)> 다람쥐 <b>도구</b>";

    @Autowired
    private DailyBatchRunner runner;

    private DescribeJob.Summary describeOn(LocalDate day) {
        clock.set(day, JOB_TIME);
        return describeJob(DAY_1).run().orElseThrow();
    }

    private void described() {
        publishDay(DAY_1, REPO, PEER);
        givenDescription(REPO, Description.of("고슴도치 문서 도구", DescriptionCategory.DOCS));
        givenDescription(PEER, Description.of("사진 도구", DescriptionCategory.MEDIA));
        assertThat(describeOn(DAY_1).created()).isEqualTo(2);
    }

    private void save(DescriptionCategory category, String summary, String notice) throws Exception {
        MvcResult result = postOnAdminPort(URL, "category", category.name(), "summary", summary);
        assertThat(result.getResponse().getStatus()).isEqualTo(303);
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/admin/repos/" + REPO + "?notice=" + notice);
    }

    private Element form() throws Exception {
        return Page.of(getOnAdminPort("/admin/repos/" + REPO)).doc().selectFirst("form.correction");
    }

    private long corrections() {
        return jdbc.queryForObject("select count(*) from repo_correction", Long.class);
    }

    @Test
    void 고치면_곧바로_W13과_W10과_다른_레포의_비슷한_레포에_쓰이고_되돌리면_AI_값이다() throws Exception {
        described();
        assertThat(open("/repos/" + PEER).mainText()).doesNotContain(REPO);

        save(DescriptionCategory.MEDIA, "다람쥐 사진 도구", "CORRECTION_SAVED");

        assertThat(open("/archive?cat=media").rowNames()).containsExactlyInAnyOrder(REPO, PEER);
        assertThat(open("/archive?cat=docs").rowNames()).isEmpty();
        assertThat(open("/archive?q=다람쥐").rowNames()).containsExactly(REPO);
        assertThat(open("/archive?q=고슴도치").rowNames()).isEmpty();
        assertThat(open("/archive").row(REPO).text()).contains("다람쥐 사진 도구", "사진·미디어");
        Page repo = open("/repos/" + REPO);
        assertThat(repo.doc().selectFirst("meta[name=description]").attr("content"))
                .isEqualTo("다람쥐 사진 도구");
        assertThat(repo.doc().selectFirst(".repo-head__tag").text()).isEqualTo("사진·미디어");
        assertThat(open("/repos/" + PEER).mainText()).contains(REPO);
        assertThat(adminDescription(REPO).toString()).contains("고슴도치 문서 도구").doesNotContain("다람쥐");

        MvcResult reset = postOnAdminPort(URL + "/reset");
        assertThat(reset.getResponse().getRedirectedUrl())
                .isEqualTo("/admin/repos/" + REPO + "?notice=CORRECTION_RESET");
        assertThat(open("/archive?cat=docs").rowNames()).containsExactly(REPO);
        assertThat(open("/archive?q=고슴도치").rowNames()).containsExactly(REPO);
    }

    @Test
    void 판단과_고쳐_쓰기에_넘기는_글은_AI_값이고_다시_써도_고친_값이_남는다() throws Exception {
        described();
        save(DescriptionCategory.MEDIA, "다람쥐 사진 도구", "CORRECTION_SAVED");
        long day2 = publishDay(DAY_2, REPO).runId();
        changeReadme(day2, REPO, readme(REPO).replace("README line 5 of " + REPO, "Now exports EPUB"));
        givenJudgement(REPO, true);
        givenDescription(
                REPO, Description.of("AI의 새 문장", DescriptionCategory.SECURITY).withChangeNote("EPUB"));
        int before = llm.requests().size();

        assertThat(describeOn(DAY_2).rewritten()).isEqualTo(1);

        List<LlmRequest> sent = llm.requests().subList(before, llm.requests().size());
        assertThat(sent)
                .hasSize(2)
                .allSatisfy(
                        r -> assertThat(r.userPrompt()).contains("고슴도치 문서 도구").doesNotContain("다람쥐", "MEDIA"));
        assertThat(open("/repos/" + REPO).doc().selectFirst(".repo-head__tag").text())
                .isEqualTo("사진·미디어");
        assertThat(form().text()).contains("AI 값: AI의 새 문장", "AI 값: 보안·암호");

        postOnAdminPort(URL + "/reset");
        assertThat(open("/repos/" + REPO).doc().selectFirst(".repo-head__tag").text())
                .isEqualTo("보안·암호");
    }

    @Test
    void 틀린_값은_400이고_저장되지_않으며_적은_글이_남고_없는_레포는_404다() throws Exception {
        described();

        MvcResult tooLong = postOnAdminPort(URL, "category", "MEDIA", "summary", "가".repeat(201));
        assertThat(tooLong.getResponse().getStatus()).isEqualTo(400);
        Element form = Page.of(tooLong).doc().selectFirst("form.correction");
        assertThat(form.selectFirst("textarea").wholeText()).isEqualTo("가".repeat(201));
        assertThat(form.select("option[selected]").eachAttr("value")).containsExactly("MEDIA");
        assertThat(form.text()).contains("한 문장 설명은 200자까지 적을 수 있어요.");
        MvcResult blank = postOnAdminPort(URL, "category", "MEDIA", "summary", "  ");
        assertThat(blank.getResponse().getStatus()).isEqualTo(400);
        assertThat(Page.of(blank).mainText()).contains("한 문장 설명을 적어 주세요.");
        assertThat(postOnAdminPort(URL, "category", "NOPE", "summary", "문장")
                        .getResponse()
                        .getStatus())
                .isEqualTo(400);
        assertThat(postOnAdminPort("/admin/repos/no/repo/correction", "category", "MEDIA", "summary", "문장")
                        .getResponse()
                        .getStatus())
                .isEqualTo(404);

        assertThat(corrections()).isZero();
    }

    @Test
    void 레포_설명이_없으면_저장하지_않고_안내로_끝난다() throws Exception {
        publishDay(DAY_1, REPO);
        assertThat(form()).isNull();

        save(DescriptionCategory.MEDIA, "문장", "CORRECTION_NO_DESCRIPTION");

        assertThat(corrections()).isZero();
    }

    @Test
    void 일반_포트는_404이고_다른_Origin은_403이며_저장되지_않는다() throws Exception {
        described();
        for (String path : List.of(URL, URL + "/reset")) {
            MvcResult normal = mvc.perform(MockMvcRequestBuilders.post(path)
                            .param("category", "MEDIA")
                            .param("summary", "문장")
                            .header(HttpHeaders.HOST, "localhost")
                            .header(HttpHeaders.ORIGIN, "http://localhost"))
                    .andReturn();
            assertThat(normal.getResponse().getStatus()).isEqualTo(404);
            MvcResult foreign =
                    postOnAdminPortWithOrigin(path, "https://evil.example", "category", "MEDIA", "summary", "문장");
            assertThat(foreign.getResponse().getStatus()).isEqualTo(403);
        }
        assertThat(corrections()).isZero();
    }

    /** 짧은 소개만 있는 레포가 다음 날 계속 있으면 그 줄의 제목이 한 문장 설명이다(DEC-50). */
    @Test
    void 고친_글은_메일과_화면에서_HTML로_해석되지_않는다() throws Exception {
        MultiDayRunner days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
        List<String> top = Stream.concat(Stream.of(REPO), MultiDayRunner.names("top", "r", 9).stream())
                .toList();
        days.runDay(DAY_1, MultiDayRunner.list(top));
        jdbc.update(
                "update introduction set hook = null, volume = 'SHORT', planned_volume = 'SHORT'"
                        + " where repo_id = ?",
                repoId(REPO));
        llm.reset();
        givenDescription(REPO, Description.of("고슴도치 문서 도구", DescriptionCategory.DOCS));
        assertThat(describeOn(DAY_1).created()).isEqualTo(1);
        save(DescriptionCategory.DOCS, HTML, "CORRECTION_SAVED");

        days.runDay(DAY_2, MultiDayRunner.list(top));

        OutgoingMail mail = days.mailOn(DAY_2);
        assertThat(mail.text()).contains(HTML);
        assertThat(mail.html()).startsWith("<").contains("&lt;b&gt;도구&lt;/b&gt;");
        List<Page> pages = List.of(
                open("/archive"),
                open("/repos/" + REPO),
                open("/archive/" + DAY_2),
                Page.of(getOnAdminPort("/admin/repos/" + REPO)));
        assertThat(pages).allSatisfy(page -> {
            assertThat(page.status()).isEqualTo(200);
            assertThat(page.html()).contains("&lt;b&gt;도구&lt;/b&gt;").doesNotContain("<b>도구");
            assertThat(page.doc().select("img[src=x]")).isEmpty();
        });
        assertThat(mail.html()).doesNotContain("<b>도구", "<img src=x");
        assertThat(mail.html()).contains(MailLinks.BASE_URL + "/repos/" + REPO);
    }
}
