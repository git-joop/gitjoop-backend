package com.gitjoop.web.rules;

import static com.gitjoop.web.admin.access.AdminRequests.admin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.core.admin.AdminQueryService;
import com.gitjoop.core.admin.AdminRepoQuery;
import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.port.AdminBatchPort;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.HomeSamples;
import com.gitjoop.core.sample.SampleCommon;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.HomeRepoView;
import com.gitjoop.core.view.HomeSampleView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
import com.gitjoop.core.view.admin.AdminAnalysisInputView;
import com.gitjoop.core.view.admin.AdminRepoCallView;
import com.gitjoop.core.view.admin.AdminRepoDescriptionView;
import com.gitjoop.core.view.admin.AdminRepoPageView;
import com.gitjoop.core.view.admin.AdminRepoVersionView;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminSettingsView;
import com.gitjoop.web.WebSliceTest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.StringTemplateResolver;

/**
 * R-10 이스케이프 시나리오 (06-code-rules.md §4 R-10). 바깥 글자 자리에 표지 글자를 넣은 모델을 이 테스트 안에서 만들어(공용 샘플은 그대로) 실제
 * 컨트롤러로 그리고(A2·A4·A5·A7·W9·W1), 그 자리의 보이는 글자에 표지 글자가 그대로 있으며 결과 전체에 src 없는 script·on… 속성이 없음을 본다. W10은 BE-072·FE-018 작업
 * 중이라 뺀다(모든 렌더링 결과 검사는 {@link RenderedPagesTest}).
 */
@WebSliceTest
class EscapedTextTest {

    static final String MARKER = "<script>gitjoop-r10</script><img src=x onerror=gitjoopR10()>";
    static final String HOST = "localhost";

    @Autowired
    MockMvc mvc;

    @Autowired
    SiteView site;

    @Autowired
    ArchiveQueryService archive;

    @Autowired
    AdminQueryService query;

    @Autowired
    AdminBatchPort batch;

    @Autowired
    AdminRepoQuery repoQuery;

    AdminSamples admins;

    /** 표지 글자를 넣은 자리: 이름과 그 자리의 요소를 고르는 선택자. */
    record Place(String name, String selector) {}

    @BeforeEach
    void fakeData() {
        admins = new AdminSamples(site.baseUrl());
        given(query.header()).willReturn(AdminSamples.adminHeader(RunEnvironment.DEVELOPMENT));
        given(batch.runningDates()).willReturn(Set.of());
    }

    String render(MockHttpServletRequestBuilder request) throws Exception {
        var response = mvc.perform(request).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        return response.getContentAsString(StandardCharsets.UTF_8);
    }

    /** 자리마다 보이는 글자가 표지 글자 그대로이고, 결과 전체에 표지에서 생긴 요소가 없다. */
    static List<String> violations(String name, String html, List<Place> places) {
        Document doc = Jsoup.parse(html);
        List<String> out = new ArrayList<>(RenderedChecks.escaped(name, html));
        for (Place place : places) {
            boolean shown =
                    doc.select(place.selector()).stream().map(Element::text).anyMatch(MARKER::equals);
            if (!shown) {
                out.add(RenderedChecks.message(
                        "R-10", name, place.name() + "에 바깥 글자가 글자 그대로 보이지 않습니다", "th:text로 내세요"));
            }
        }
        return out;
    }

    @Test
    void A2_AI_원본_출력과_AI_실패_이유() throws Exception {
        AdminRunDetailView sample = admins.adminRun("sent").model();
        AdminRepoView r = sample.repos().getFirst();
        AdminRepoView marked = new AdminRepoView(
                r.rank(),
                r.rankLabel(),
                r.fullName(),
                r.githubUrl(),
                r.anchorId(),
                r.kindLabel(),
                r.volumeLabel(),
                r.skipLabel(),
                r.shortReasonLabel(),
                r.shortReasonDetail(),
                r.analysisStatus(),
                MARKER,
                MARKER,
                r.aiModel(),
                r.refusal(),
                r.cost(),
                r.analyzedAtLabel(),
                r.inputUrl(),
                r.reanalyzeUrl(),
                r.reanalyzable());
        given(query.runDetail(any(), any()))
                .willReturn(new AdminRunDetailView(
                        sample.summary(),
                        sample.exists(),
                        List.of(marked),
                        sample.mailUrl(),
                        sample.previewResendable(),
                        sample.batchRunnable()));

        String html = render(admin(get("/admin/runs/" + SampleCommon.ADMIN_TODAY), HOST));

        assertThat(violations(
                        "A2 날짜 상세",
                        html,
                        List.of(
                                new Place("AI 원본 출력", "h3:containsOwn(AI 원본 출력) + pre"),
                                new Place("AI 실패 이유", "h3:containsOwn(AI 실패 이유) + pre"))))
                .isEmpty();
    }

    @Test
    void A2_AI_모델과_거절() throws Exception {
        AdminRunDetailView sample = admins.adminRun("failed").model();
        AdminRepoView r = sample.repos().getFirst();
        AdminRepoView marked = new AdminRepoView(
                r.rank(),
                r.rankLabel(),
                r.fullName(),
                r.githubUrl(),
                r.anchorId(),
                r.kindLabel(),
                r.volumeLabel(),
                r.skipLabel(),
                r.shortReasonLabel(),
                r.shortReasonDetail(),
                r.analysisStatus(),
                r.aiRawOutput(),
                r.aiFailureReason(),
                MARKER,
                MARKER,
                r.cost(),
                r.analyzedAtLabel(),
                r.inputUrl(),
                r.reanalyzeUrl(),
                r.reanalyzable());
        given(query.runDetail(any(), any()))
                .willReturn(new AdminRunDetailView(
                        sample.summary(),
                        sample.exists(),
                        List.of(marked),
                        sample.mailUrl(),
                        sample.previewResendable(),
                        sample.batchRunnable()));

        String html = render(admin(get("/admin/runs/" + SampleCommon.ADMIN_TODAY), HOST));

        assertThat(violations(
                        "A2 날짜 상세",
                        html,
                        List.of(
                                new Place("AI 모델", "table.repos tr.repo > td:nth-child(7)"),
                                new Place("거절", "tr.repo-detail details > summary + p"))))
                .isEmpty();
    }

    @Test
    void A5_AI_모델과_거절_시_다시_요청할_모델() throws Exception {
        AdminSettingsView s = admins.adminSettings("production").model();
        given(query.settings())
                .willReturn(new AdminSettingsView(
                        s.environmentLabel(),
                        s.previewMode(),
                        MARKER,
                        s.llmEffort(),
                        MARKER,
                        s.dailyCostLimit(),
                        s.scheduleEnabled(),
                        s.deadlineEnabled(),
                        s.publicBaseUrl(),
                        s.operatorAddress(),
                        s.secrets()));

        String html = render(admin(get("/admin/settings"), HOST));

        assertThat(violations(
                        "A5 설정 확인",
                        html,
                        List.of(
                                new Place("AI 모델", "table.settings tr:has(th:containsOwn(AI 모델)) td"),
                                new Place(
                                        "거절 시 다시 요청할 모델", "table.settings tr:has(th:containsOwn(거절 시 다시 요청할 모델)) td"))))
                .isEmpty();
    }

    @Test
    void A7_호출_모델과_거절() throws Exception {
        AdminRepoPageView s = admins.adminRepo("hidden").model();
        AdminRepoPageView marked = new AdminRepoPageView(
                s.fullName(),
                s.githubUrl(),
                s.publicUrl(),
                s.remakeUrl(),
                s.imageLabel(),
                s.hasImage(),
                s.imageHidden(),
                s.imageUrl(),
                s.imageActionUrl(),
                s.description(),
                s.versions(),
                List.of(new AdminRepoCallView("11/28", "새로 만들기", "실패", MARKER, null, "$0.00", "거절", MARKER, null)));
        given(repoQuery.repoPage(anyString(), anyString())).willReturn(Optional.of(marked));

        String html = render(admin(get("/admin/repos/acme/turbo-lint"), HOST));

        assertThat(violations(
                        "A7 레포 상세",
                        html,
                        List.of(
                                new Place("호출 모델", "table.calls tr.call > td:nth-child(4)"),
                                new Place("거절", "table.calls tr.call > td:nth-child(7) > .reason-detail"))))
                .isEmpty();
    }

    @Test
    void A4_사용자_프롬프트() throws Exception {
        AdminAnalysisInputView s = admins.adminInput("default").model();
        given(query.inputView(any(), any(), any()))
                .willReturn(Optional.of(new AdminAnalysisInputView(
                        s.date(), s.dateLabel(), s.fullName(), s.backUrl(), s.systemPrompt(), MARKER)));

        String html =
                render(admin(get("/admin/runs/" + SampleCommon.ADMIN_TODAY + "/repos/acme/turbo-lint/input"), HOST));

        assertThat(violations("A4 AI 입력", html, List.of(new Place("사용자 프롬프트", "h2:containsOwn(사용자 프롬프트) + pre"))))
                .isEmpty();
    }

    @Test
    void A7_레포_설명_한_문장_흐름_한_줄_AI_원본_출력_판_변경_한_줄() throws Exception {
        AdminRepoPageView s = admins.adminRepo("described").model();
        AdminRepoDescriptionView d = s.description();
        assertThat(d).isNotNull();
        AdminRepoPageView marked = new AdminRepoPageView(
                s.fullName(),
                s.githubUrl(),
                s.publicUrl(),
                s.remakeUrl(),
                s.imageLabel(),
                s.hasImage(),
                s.imageHidden(),
                s.imageUrl(),
                s.imageActionUrl(),
                new AdminRepoDescriptionView(
                        d.dateLabel(),
                        d.kindLabel(),
                        d.categoryLabel(),
                        MARKER,
                        d.features(),
                        d.what(),
                        d.how(),
                        List.of(MARKER),
                        d.who(),
                        d.changeNote()),
                List.of(new AdminRepoVersionView("12/2", "관리자 다시 만들기", MARKER, true)),
                List.of(new AdminRepoCallView("12/2", "관리자 다시 만들기", "성공", null, null, "$0.08", null, null, MARKER)));
        given(repoQuery.repoPage(anyString(), anyString())).willReturn(Optional.of(marked));

        String html = render(admin(get("/admin/repos/acme/turbo-lint"), HOST));

        assertThat(violations(
                        "A7 레포 상세",
                        html,
                        List.of(
                                new Place("레포 설명 한 문장", "table.description tr:has(th:containsOwn(한 문장)) td"),
                                new Place("흐름 한 줄", "table.description tr:has(th:containsOwn(흐름)) li"),
                                new Place("AI 원본 출력", "tr.repo-detail details pre"),
                                new Place("판 변경 한 줄", "table.versions tbody td:nth-child(3)"))))
                .isEmpty();
    }

    /** 쉬운 설명이 없어 한 줄 소개가 나오는 첫 카드의 한 줄 소개와, 1위의 목차 이름·쉬운 설명에 표지 글자를 넣은 digest. */
    DigestView markedDigest() {
        DigestView d = new DigestSamples(site.baseUrl()).digestFull();
        List<RepoCardView> newRepos = new ArrayList<>();
        for (RepoCardView c : d.newRepos()) {
            newRepos.add(c.rank() == 1 ? markedSample(c) : c.showOneLiner() ? withOneLiner(c, MARKER) : c);
        }
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                d.newCount(),
                d.countLabel(),
                newRepos,
                d.stayRepos().stream().map(EscapedTextTest::withTitle).toList(),
                d.emptyHandedFace(),
                d.archiveUrl(),
                d.pageUrl());
    }

    static StayLineView withTitle(StayLineView l) {
        return new StayLineView(
                l.fullName(),
                l.githubUrl(),
                l.anchorId(),
                l.detailUrl(),
                l.repoLink(),
                l.rank(),
                l.rankLabel(),
                l.dayLabel(),
                l.rankMove(),
                l.releaseLabel(),
                MARKER);
    }

    static RepoCardView withOneLiner(RepoCardView c, String oneLiner) {
        return new RepoCardView(
                c.kind(),
                c.fullName(),
                c.githubUrl(),
                c.anchorId(),
                c.detailUrl(),
                c.repoLink(),
                c.rank(),
                c.rankLabel(),
                c.rankChange(),
                c.trend(),
                c.face(),
                c.entryTag(),
                c.todayStars(),
                c.totalStars(),
                c.ageLabel(),
                c.hook(),
                c.label(),
                oneLiner,
                c.returnNote(),
                c.easyExplanation(),
                c.reason(),
                c.evidenceText(),
                c.detail(),
                c.detailView());
    }

    @Test
    void W9_아카이브_날짜별_상세_카드_한_줄_소개와_계속_있는_레포의_제목() throws Exception {
        given(archive.digest(any())).willReturn(Optional.of(markedDigest()));

        String html = render(get("/archive/2025-11-25"));

        assertThat(violations(
                        "W9 날짜별",
                        html,
                        List.of(
                                new Place("카드 한 줄 소개", "article.card > p.pre-line"),
                                new Place("쉬운 설명", ".intro-easy p"),
                                new Place("목차 이름", ".digest-contents__label"),
                                new Place("계속 있는 레포의 제목", ".stay-row__title"))))
                .isEmpty();
    }

    @Test
    void W1_레포_제목과_소개_글의_쉬운_설명과_왜_주목받나요() throws Exception {
        HomePreviewView latest = Objects.requireNonNull(new HomeSamples(site.baseUrl()).home("latest"));
        HomeSampleView sample = Objects.requireNonNull(latest.sample());
        given(archive.home())
                .willReturn(Optional.of(new HomePreviewView(
                        latest.boardTitle(),
                        latest.dateLabel(),
                        latest.pageUrl(),
                        List.of(marked(latest.board().getFirst())),
                        List.of(marked(latest.more().getFirst())),
                        new HomeSampleView(marked(sample.repo()), markedSample(sample.card())))));

        String html = render(get("/"));

        assertThat(violations(
                        "W1 첫 화면",
                        html,
                        List.of(
                                new Place("주운 레포 판 제목", ".home-board h3 a"),
                                new Place("4~10위 제목", ".home-more h3 a"),
                                new Place("4~10위 언어", ".home-more .lang-dot + span"),
                                new Place("소개 글 제목", ".home-story h3 a"),
                                new Place("쉬운 설명", "p.home-story__easy"),
                                new Place("왜 주목받나요", ".home-story__why p"))))
                .isEmpty();
    }

    static HomeRepoView marked(HomeRepoView r) {
        return new HomeRepoView(
                r.rank(),
                r.lead(),
                r.rankLabel(),
                r.mole(),
                r.moleAlt(),
                MARKER,
                r.detailUrl(),
                r.owner(),
                r.name(),
                r.githubUrl(),
                MARKER,
                "other",
                r.totalStars(),
                r.todayStars());
    }

    static RepoCardView markedSample(RepoCardView c) {
        return new RepoCardView(
                c.kind(),
                c.fullName(),
                c.githubUrl(),
                c.anchorId(),
                c.detailUrl(),
                c.repoLink(),
                c.rank(),
                c.rankLabel(),
                c.rankChange(),
                c.trend(),
                c.face(),
                c.entryTag(),
                c.todayStars(),
                c.totalStars(),
                c.ageLabel(),
                c.hook(),
                MARKER,
                c.oneLiner(),
                c.returnNote(),
                MARKER,
                MARKER,
                c.evidenceText(),
                c.detail(),
                c.detailView());
    }

    /** 이 시나리오 검사의 어긴 예시가 R-10 메시지로 실패한다 (06 §6-3). */
    @Nested
    class 어긴_예시 {

        static final Place PLACE = new Place("한 줄 소개", "p.line");

        static String fragment(String template) {
            SpringTemplateEngine engine = new SpringTemplateEngine();
            engine.setTemplateResolver(new StringTemplateResolver());
            return engine.process(
                    "<!DOCTYPE html><html lang=\"ko\"><head><title>t</title></head><body>" + template
                            + "</body></html>",
                    new Context(null, Map.of("x", MARKER)));
        }

        @Test
        void 표지_글자를_th_utext로_낸_조각은_실패한다() {
            assertThat(violations(
                            "pages/example", fragment("<p class=\"line\" th:utext=\"${x}\">x</p>"), List.of(PLACE)))
                    .isNotEmpty()
                    .allSatisfy(v -> assertThat(v)
                            .startsWith("[R-10] pages/example: ")
                            .endsWith("(design/06-code-rules.md R-10)"))
                    .anySatisfy(v -> assertThat(v).contains("한 줄 소개에 바깥 글자가 글자 그대로 보이지 않습니다"))
                    .anySatisfy(v -> assertThat(v).contains("<script>가 생겼습니다"))
                    .anySatisfy(v -> assertThat(v).contains("<img onerror>가 생겼습니다"));
        }

        @Test
        void 표지_글자를_th_text로_낸_조각은_통과한다() {
            assertThat(violations(
                            "pages/example", fragment("<p class=\"line\" th:text=\"${x}\">x</p>"), List.of(PLACE)))
                    .isEmpty();
        }

        @Test
        void 자리에_표지_글자가_없으면_실패한다() {
            assertThat(violations("pages/example", fragment("<p class=\"line\">다른 글자</p>"), List.of(PLACE)))
                    .singleElement()
                    .satisfies(v -> assertThat(v).startsWith("[R-10] pages/example: 한 줄 소개에"));
        }
    }
}
