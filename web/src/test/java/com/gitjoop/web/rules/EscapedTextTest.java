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
import com.gitjoop.core.inquiry.InquiryAdminService;
import com.gitjoop.core.port.AdminBatchPort;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.HomeSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.sample.SampleCommon;
import com.gitjoop.core.view.DetailBlockView;
import com.gitjoop.core.view.DetailColumnView;
import com.gitjoop.core.view.DetailColumnsView;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.HomeRepoView;
import com.gitjoop.core.view.HomeSampleView;
import com.gitjoop.core.view.InlineKind;
import com.gitjoop.core.view.InlineSpan;
import com.gitjoop.core.view.IntroArticleView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.ParagraphView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoImageView;
import com.gitjoop.core.view.RepoInfoView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SimilarRepoView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
import com.gitjoop.core.view.admin.AdminAnalysisInputView;
import com.gitjoop.core.view.admin.AdminCorrectionView;
import com.gitjoop.core.view.admin.AdminInquiryListView;
import com.gitjoop.core.view.admin.AdminInquiryRowView;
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
 * 컨트롤러로 그리고(A2·A4·A5·A7·W9·W1·W10), 그 자리의 보이는 글자에 표지 글자가 그대로 있으며 결과 전체에 src 없는 script·on… 속성이 없음을 본다(모든 렌더링 결과 검사는
 * {@link RenderedPagesTest}).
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

    @Autowired
    InquiryAdminService inquiries;

    AdminSamples admins;

    /** 표지 글자를 넣은 자리: 이름, 그 자리의 요소를 고르는 선택자, 볼 속성(비어 있으면 보이는 글자), 그 자리에 있어야 할 글자 전체. */
    record Place(String name, String selector, String attribute, String expected) {

        Place(String name, String selector) {
            this(name, selector, "", MARKER);
        }

        Place(String name, String selector, String expected) {
            this(name, selector, "", expected);
        }

        String shown(Element element) {
            return attribute.isEmpty() ? element.text() : element.attr(attribute);
        }
    }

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
                    doc.select(place.selector()).stream().map(place::shown).anyMatch(place.expected()::equals);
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
    void A9_문의_내용() throws Exception {
        AdminInquiryListView s = admins.adminInquiries("filtered").model();
        AdminInquiryRowView r = s.rows().getFirst();
        AdminInquiryRowView marked = new AdminInquiryRowView(
                r.id(),
                r.anchorId(),
                r.receivedAtLabel(),
                r.kindLabel(),
                MARKER,
                r.checked(),
                r.checkedLabel(),
                r.checkUrl());
        given(inquiries.list(any(), any()))
                .willReturn(new AdminInquiryListView(s.filters(), List.of(marked), s.filter(), s.page(), s.pager()));

        String html = render(admin(get("/admin/inquiries"), HOST));

        assertThat(violations("A9 문의", html, List.of(new Place("내용", "tr#" + r.anchorId() + " pre"))))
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
                s.correction(),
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
        AdminCorrectionView c = s.correction();
        assertThat(c).isNotNull();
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
                new AdminCorrectionView(
                        c.saveUrl(),
                        c.resetUrl(),
                        c.categories(),
                        MARKER,
                        c.aiCategoryLabel(),
                        MARKER,
                        c.statusLabel(),
                        c.corrected(),
                        c.summaryError()),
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
                                new Place("고칠 한 문장 설명", "form.correction textarea[name=summary]"),
                                new Place("한 문장 설명의 AI 값", "form.correction textarea ~ p.hint > span"),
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
                PREHEADER,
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
                                new Place("계속 있는 레포의 제목", ".stay-row__title"),
                                new Place("meta description", "head > meta[name=description]", "content", PREHEADER),
                                new Place(
                                        "og:description",
                                        "head > meta[property=og:description]",
                                        "content",
                                        PREHEADER))))
                .isEmpty();
    }

    @Test
    void W1_레포_제목과_소개_글의_한_줄_소개와_왜_주목받나요() throws Exception {
        HomePreviewView latest = Objects.requireNonNull(new HomeSamples(site.baseUrl()).home("latest"));
        HomeSampleView sample = Objects.requireNonNull(latest.sample());
        given(archive.home())
                .willReturn(Optional.of(new HomePreviewView(
                        latest.boardTitle(),
                        latest.dateLabel(),
                        latest.pageUrl(),
                        List.of(marked(latest.board().getFirst())),
                        List.of(marked(latest.more().getFirst())),
                        new HomeSampleView(
                                marked(sample.repo()),
                                withOneLiner(markedSample(sample.card()), MARKER),
                                sample.pickedNote()))));

        String html = render(get("/"));

        assertThat(violations(
                        "W1 첫 화면",
                        html,
                        List.of(
                                new Place("주운 레포 판 제목", ".home-board h3 a"),
                                new Place("4~10위 제목", ".home-more h3 a"),
                                new Place("4~10위 언어", ".home-more .lang-dot + span"),
                                new Place("소개 글 제목", ".home-story h3 a"),
                                new Place("한 줄 소개", "p.home-story__line"),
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
                c.detailView());
    }

    /** 자리마다 다른 표지 글자. 한 자리가 빠지거나 다른 자리의 글자가 대신 나오면 그 자리 이름으로 드러난다. */
    static String mark(String place) {
        return place + MARKER;
    }

    /**
     * 레포 이름은 title과 og:title에도 나온다. title 안에서는 태그가 요소가 되지 않으므로 이스케이프가 빠지면 title이 닫히게 하고, 속성에서는
     * 따옴표로 속성이 닫히게 한다.
     */
    static final String FULL_NAME = "레포 '이름'\"></title>" + MARKER;

    /** 속성 자리는 이스케이프가 빠지면 속성이 닫히게 따옴표를 앞에 둔다. */
    static final String SUMMARY = "한 문장 설명\">" + MARKER;

    static final String PREHEADER = "그날 미리보기 문구\">" + MARKER;

    static final String IMAGE_ALT = "이미지\">" + MARKER + " 레포 이미지";

    /** 비슷한 레포의 owner는 첫 빗금 앞까지라 빗금이 없는 표지를 쓴다. */
    static final String SIMILAR_OWNER = "비슷한 레포 owner<img src=x onerror=gitjoopR10()>";

    List<Place> repoPlaces() {
        return List.of(
                new Place("큰 제목", "h1.repo-head__title", mark("큰 제목")),
                new Place("쉽게 설명하면", ".repo-intro > .intro-easy > p", mark("쉽게 설명하면")),
                new Place("왜 주목받나요", ".repo-intro > .intro-reason > p.pre-line", mark("왜 주목받나요")),
                new Place("근거 줄", ".repo-intro > .intro-reason > p.muted", "근거: " + mark("근거 줄")),
                new Place("소제목", ".detail-section > h3", mark("소제목")),
                new Place("문단의 보통 글자", ".detail-section > p", mark("문단의 보통 글자")),
                new Place("문단의 굵게", ".detail-section > p > strong", mark("문단의 굵게")),
                new Place("문단의 명령어 조각", ".detail-section > p > code", mark("문단의 명령어 조각")),
                new Place("버전 줄", ".detail-section > p.detail-release", mark("버전 줄")),
                new Place("목록 항목", "ul.detail-list > li", mark("목록 항목")),
                new Place("흐름 단계의 이름", ".detail-flow__name", mark("흐름 단계의 이름")),
                new Place("흐름 단계의 설명", ".detail-flow__desc", mark("흐름 단계의 설명")),
                new Place("나란히 놓는 그림의 설명", ".detail-columns > figcaption", mark("나란히 놓는 그림의 설명")),
                new Place("나란히 놓는 그림의 칸 이름", ".detail-columns__name", mark("나란히 놓는 그림의 칸 이름")),
                new Place("나란히 놓는 그림의 줄", ".detail-columns__line", mark("나란히 놓는 그림의 줄")),
                new Place("나란히 놓는 그림의 결과", ".detail-columns__result", mark("나란히 놓는 그림의 결과")),
                new Place("예시 상자", "pre.detail-code > code", mark("예시 상자")),
                new Place("큰 제목 위 owner", ".repo-head__name > span", mark("큰 제목 위 owner") + "/"),
                new Place("큰 제목 위 name", ".repo-head__name > b", mark("큰 제목 위 name")),
                new Place("머리의 언어", ".repo-head__meta .lang-dot + span", mark("머리의 언어")),
                new Place("토픽", ".repo-head__topic", "#" + mark("토픽")),
                new Place("레포 정보의 언어", ".info-list__row:has(dt:containsOwn(언어)) > dd", mark("레포 정보의 언어")),
                new Place("라이선스", ".info-list__row:has(dt:containsOwn(라이선스)) > dd", mark("라이선스")),
                new Place("비슷한 레포의 owner", ".similar-list__name > span", SIMILAR_OWNER + "/"),
                new Place("비슷한 레포의 name", ".similar-list__name > b", mark("비슷한 레포의 name")),
                new Place("소개 기록의 그날 한 줄", ".intro-log__line", mark("소개 기록의 그날 한 줄")),
                new Place("레포 이미지의 alt", "img.repo-image", "alt", IMAGE_ALT),
                new Place("title", "head > title", FULL_NAME + " - " + mark("큰 제목") + " · " + site.name()),
                new Place("meta description", "head > meta[name=description]", "content", SUMMARY),
                new Place("og:title", "head > meta[property=og:title]", "content", FULL_NAME + " - " + mark("큰 제목")),
                new Place("og:description", "head > meta[property=og:description]", "content", SUMMARY));
    }

    static ParagraphView paragraph(InlineKind kind, String text) {
        return new ParagraphView(List.of(new InlineSpan(kind, text)));
    }

    static ParagraphView plain(String place) {
        return paragraph(InlineKind.TEXT, mark(place));
    }

    static DetailBlockView textBlock(InlineKind kind, String place) {
        return new DetailBlockView(paragraph(kind, mark(place)), null, List.of(), List.of(), null, null);
    }

    static DetailView markedDetail() {
        return new DetailView(
                2,
                List.of(new DetailSectionView(
                        mark("소제목"),
                        List.of(
                                textBlock(InlineKind.TEXT, "문단의 보통 글자"),
                                textBlock(InlineKind.BOLD, "문단의 굵게"),
                                textBlock(InlineKind.CODE, "문단의 명령어 조각"),
                                new DetailBlockView(null, mark("버전 줄"), List.of(plain("목록 항목")), List.of(), null, null),
                                new DetailBlockView(
                                        null,
                                        null,
                                        List.of(),
                                        List.of(new FlowStepView(
                                                "1",
                                                mark("흐름 단계의 이름"),
                                                plain("흐름 단계의 설명").spans())),
                                        null,
                                        null),
                                new DetailBlockView(
                                        null,
                                        null,
                                        List.of(),
                                        List.of(),
                                        new DetailColumnsView(
                                                false,
                                                plain("나란히 놓는 그림의 설명"),
                                                List.of(new DetailColumnView(
                                                        mark("나란히 놓는 그림의 칸 이름"), List.of(plain("나란히 놓는 그림의 줄")))),
                                                plain("나란히 놓는 그림의 결과")),
                                        null),
                                new DetailBlockView(null, null, List.of(), List.of(), null, mark("예시 상자"))))));
    }

    static RepoCardView markedArticleCard(RepoCardView c) {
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
                c.oneLiner(),
                c.returnNote(),
                c.easyExplanation(),
                mark("왜 주목받나요"),
                mark("근거 줄"),
                markedDetail());
    }

    static RepoPageView markedRepo(RepoPageView r) {
        IntroArticleView intro = Objects.requireNonNull(r.intro());
        RepoImageView image = Objects.requireNonNull(r.image());
        IntroLogView log = r.log().getFirst();
        return new RepoPageView(
                FULL_NAME,
                mark("큰 제목 위 owner"),
                mark("큰 제목 위 name"),
                r.githubUrl(),
                new RepoImageView(image.url(), image.width(), image.height(), IMAGE_ALT),
                mark("큰 제목"),
                SUMMARY,
                mark("머리의 언어"),
                "other",
                r.categoryLabel(),
                List.of(mark("토픽")),
                new RepoInfoView(
                        r.info().starsLabel(),
                        r.info().starsAsOfLabel(),
                        mark("레포 정보의 언어"),
                        mark("라이선스"),
                        r.info().firstIntroLabel()),
                new IntroArticleView(
                        markedArticleCard(intro.card()), List.of(mark("쉽게 설명하면")), intro.dayNote(), intro.dayUrl()),
                r.introDays(),
                List.of(new IntroLogView(
                        log.dateLabel(),
                        log.rankLabel(),
                        log.face(),
                        mark("소개 기록의 그날 한 줄"),
                        false,
                        log.dayUrl(),
                        log.introUrl())),
                List.of(new SimilarRepoView(
                        SIMILAR_OWNER + "/" + mark("비슷한 레포의 name"),
                        "/repos/biomejs/biome",
                        r.similar().getFirst().tile())));
    }

    /** 소개 글도 한 문장 설명도 없어 큰 제목이 owner/name인 레포. */
    static RepoPageView untitledRepo(RepoPageView r) {
        return new RepoPageView(
                FULL_NAME,
                r.owner(),
                r.name(),
                r.githubUrl(),
                r.image(),
                null,
                null,
                r.language(),
                r.languageTone(),
                r.categoryLabel(),
                r.topics(),
                r.info(),
                null,
                r.introDays(),
                r.log(),
                r.similar());
    }

    String renderRepo(RepoPageView repo) throws Exception {
        given(archive.repoPage(anyString(), anyString(), any())).willReturn(Optional.of(repo));
        return render(get("/repos/acme/turbo-lint"));
    }

    @Test
    void W10_레포_상세의_소개_글과_자세한_분석과_릴리스와_GitHub_값과_소개_기록과_속성() throws Exception {
        String html = renderRepo(markedRepo(new RepoPageSamples(site.baseUrl()).repo()));

        assertThat(violations("W10 레포 상세", html, repoPlaces())).isEmpty();
    }

    @Test
    void W10_소개_글과_한_문장_설명이_없는_레포의_큰_제목() throws Exception {
        String html = renderRepo(untitledRepo(new RepoPageSamples(site.baseUrl()).shortOnly()));

        assertThat(violations(
                        "W10 레포 상세",
                        html,
                        List.of(
                                new Place("owner/name 큰 제목", "h1.repo-head__title", FULL_NAME),
                                new Place("title", "head > title", FULL_NAME + " · " + site.name()),
                                new Place("og:title", "head > meta[property=og:title]", "content", FULL_NAME))))
                .isEmpty();
    }

    @Test
    void W10_표지_글자가_없는_화면에서는_모든_자리가_이름으로_드러난다() throws Exception {
        String html = renderRepo(new RepoPageSamples(site.baseUrl()).shortOnly());

        assertThat(violations("W10 레포 상세", html, repoPlaces()))
                .containsExactlyElementsOf(repoPlaces().stream()
                        .map(place -> RenderedChecks.message(
                                "R-10", "W10 레포 상세", place.name() + "에 바깥 글자가 글자 그대로 보이지 않습니다", "th:text로 내세요"))
                        .toList());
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

        @Test
        void 자리의_요소가_없으면_실패한다() {
            assertThat(violations("pages/example", fragment("<p th:text=\"${x}\">x</p>"), List.of(PLACE)))
                    .singleElement()
                    .satisfies(v -> assertThat(v).startsWith("[R-10] pages/example: 한 줄 소개에"));
        }

        @Test
        void 다른_자리의_표지_글자가_나오면_실패한다() {
            Place other = new Place("한 줄 소개", "p.line", mark("한 줄 소개"));

            assertThat(violations(
                            "pages/example", fragment("<p class=\"line\" th:text=\"${x}\">x</p>"), List.of(other)))
                    .singleElement()
                    .satisfies(v -> assertThat(v).startsWith("[R-10] pages/example: 한 줄 소개에"));
        }

        @Test
        void 이스케이프하지_않은_title과_속성은_실패한다() {
            String name = "pages/example";
            Place title = new Place("title", "head > title", FULL_NAME);
            Place alt = new Place("alt", "img", "alt", IMAGE_ALT);

            assertThat(violations(name, "<head><title>" + FULL_NAME + "</title></head>", List.of(title)))
                    .anySatisfy(v -> assertThat(v).contains("title에 바깥 글자가"))
                    .anySatisfy(v -> assertThat(v).contains("<script>가 생겼습니다"));
            Place ogTitle = new Place("og:title", "head > meta[property=og:title]", "content", FULL_NAME);
            assertThat(violations(
                            name,
                            "<head><meta property=\"og:title\" content=\"" + FULL_NAME + "\"></head>",
                            List.of(ogTitle)))
                    .anySatisfy(v -> assertThat(v).contains("og:title에 바깥 글자가"))
                    .anySatisfy(v -> assertThat(v).contains("<script>가 생겼습니다"));
            assertThat(violations(name, "<body><img alt=\"" + IMAGE_ALT + "\"></body>", List.of(alt)))
                    .anySatisfy(v -> assertThat(v).contains("alt에 바깥 글자가"))
                    .anySatisfy(v -> assertThat(v).contains("<script>가 생겼습니다"));
        }
    }
}
