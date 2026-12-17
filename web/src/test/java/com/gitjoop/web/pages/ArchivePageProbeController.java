package com.gitjoop.web.pages;

import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.HomeSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.InlineKind;
import com.gitjoop.core.view.InlineSpan;
import com.gitjoop.core.view.LatestDetailView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.ParagraphView;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoInfoView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeForm;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 테스트 전용: FE-002의 실제 화면 템플릿(pages/home, archive-list, archive-detail, repo)을
 * 05-tickets.md §3.1 가짜 데이터(DigestSamples·ArchiveSamples)와 테스트용 {@code meta}로 렌더링한다.
 * 실제 컨트롤러(BE-011)와 상관없이 템플릿만 본다.
 *
 * <p>DigestSamples에 없는 시나리오: digest {@code xss}(AI 글에 HTML이 섞인 날), {@code no-rows}(소개 행 0개), {@code detail}(자세한 분석
 * 새 형식·이전 줄글·없음 카드, FE-007), home {@code faces}, repo {@code prose-detail}(줄글 자세한 분석)·{@code no-meta}(별·언어·분류·토픽·라이선스
 * 없음)·{@code topics-only}(토픽만, FE-026).
 */
@Controller
class ArchivePageProbeController {

    static final String PATH = "/_test/pages/";
    static final String XSS = "<script>alert('x')</script><b>굵게</b>";

    private final DigestSamples samples;
    private final HomeSamples homes;
    private final ArchiveSamples archives;
    private final RepoPageSamples repoPages;

    ArchivePageProbeController(SiteView site) {
        this.samples = new DigestSamples(site.baseUrl());
        this.homes = new HomeSamples(site.baseUrl());
        this.archives = new ArchiveSamples(site.baseUrl());
        this.repoPages = new RepoPageSamples(site.baseUrl());
    }

    @GetMapping(PATH + "{page}")
    String page(@PathVariable String page, @RequestParam String scenario, Model model) {
        model.addAttribute("meta", meta(page));
        switch (page) {
            case "home" -> {
                model.addAttribute("form", SubscribeForm.blank()); // GET W1은 errors를 넣지 않을 수 있다
                model.addAttribute("latest", latest(scenario));
            }
            case "archive-list" -> model.addAttribute("archive", archives.archive(scenario));
            case "archive-detail" -> model.addAttribute("digest", digest(scenario));
            case "repo" -> model.addAttribute("repo", repo(scenario));
            default -> throw new IllegalArgumentException(page);
        }
        return "pages/" + page;
    }

    /** 화면마다 다른 meta: 템플릿이 기본값이 아니라 모델 값을 출력하는지 본다. */
    static PageMeta meta(String page) {
        return new PageMeta("제목 " + page + " · 깃줍", "설명 " + page, false);
    }

    /** W1 {@code latest}. {@code faces}: 응원 얼굴인 1위와, 표정도 hook도 없는 짧은 소개 둘(처음 들어온·다시 돌아온)이 섞인 미리보기(FE-011, BE-103). */
    private @Nullable HomePreviewView latest(String scenario) {
        if (scenario.equals("faces")) {
            DigestView d = samples.digestFull();
            List<RepoCardView> cards = d.newRepos();
            RepoCardView returnedShort = samples.digestSmall().newRepos().get(2);
            return withTop3(d, List.of(cards.get(0), cards.get(3), returnedShort));
        }
        if (scenario.equals("no-face")) {
            DigestView d = samples.digestFull();
            return withTop3(d, List.of(noFaceCard()));
        }
        return homes.home(scenario);
    }

    private static HomePreviewView withTop3(DigestView d, List<RepoCardView> top3) {
        return new HomePreviewView("오늘 주운 레포", d.dateLabel(), d.pageUrl(), List.of(), List.of(), null, top3);
    }

    private RepoPageView repo(String scenario) {
        RepoPageView base = repoPages.repoPage("repo");
        return switch (scenario) {
            case "prose-detail" -> proseDetailRepo(base);
            case "no-meta" -> withHead(base, withoutInfo(base.info()), null, null, List.of());
            case "topics-only" -> withHead(base, base.info(), null, null, List.of("linter"));
            default -> repoPages.repoPage(scenario);
        };
    }

    /** FE-026: 가장 최근 자세한 분석 카드가 줄글({@code detailView == null}, {@code detail}만 있음)인 W10. */
    static RepoPageView proseDetailRepo(RepoPageView base) {
        LatestDetailView l = Objects.requireNonNull(base.latestDetail());
        return withLatest(base, new LatestDetailView(l.headingNote(), l.dayUrl(), l.dayLinkLabel(), proseCard()));
    }

    static RepoPageView withHead(
            RepoPageView r,
            RepoInfoView info,
            @Nullable String language,
            @Nullable String categoryLabel,
            List<String> topics) {
        return new RepoPageView(
                r.fullName(),
                r.owner(),
                r.name(),
                r.githubUrl(),
                r.tile(),
                r.image(),
                r.headline(),
                r.summary(),
                language,
                LanguageTone.of(language),
                categoryLabel,
                topics,
                r.description(),
                info,
                r.changes(),
                r.latestDetail(),
                r.latest(),
                r.log(),
                r.similar());
    }

    /** BE-103: 별 수·언어·라이선스를 모르는 레포의 정보. */
    private static RepoInfoView withoutInfo(RepoInfoView i) {
        return new RepoInfoView(null, null, null, null, i.firstIntroLabel(), i.descriptionDateLabel());
    }

    private static RepoPageView withLatest(RepoPageView r, LatestDetailView latest) {
        return new RepoPageView(
                r.fullName(),
                r.owner(),
                r.name(),
                r.githubUrl(),
                r.tile(),
                r.image(),
                r.headline(),
                r.summary(),
                r.language(),
                r.languageTone(),
                r.categoryLabel(),
                r.topics(),
                r.description(),
                r.info(),
                r.changes(),
                latest,
                r.latest(),
                r.log(),
                r.similar());
    }

    private DigestView digest(String scenario) {
        return switch (scenario) {
            case "xss" -> withNew(samples.digestFull(), List.of(xssCard()));
            case "no-rows" -> withNew(samples.digestFull(), List.of());
            case "detail" -> withNew(samples.digestFull(), List.of(detailCard(), proseCard(), noDetailCard()));
            default -> samples.digest(scenario);
        };
    }

    /** 새로 들어온 레포만 {@code cards}인 날(계속 있는 레포 없음). {@code cards}가 비면 소개 행이 하나도 없는 날. */
    private static DigestView withNew(DigestView d, List<RepoCardView> cards) {
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                cards.size(),
                cards.isEmpty() ? "오늘은 새 레포가 없어요" : "오늘 주운 레포 " + cards.size() + "개",
                cards,
                List.of(),
                null,
                d.archiveUrl(),
                d.pageUrl());
    }

    static final String DETAIL_ANCHOR = "new--form";
    static final String DETAIL_XSS = "<script>alert(1)</script>";

    /** FE-007 새 형식: 소제목 3개, 2번만 흐름(3단계), 1번 첫 문단은 CODE·TEXT·BOLD가 붙은 조각, 3번 문단에 HTML이 섞인 TEXT. */
    static DetailView detailView() {
        return new DetailView(List.of(
                new DetailSectionView(
                        DETAIL_ANCHOR + ":1",
                        "1",
                        "어떤 프로젝트인가요",
                        List.of(
                                paragraph(
                                        span(InlineKind.CODE, "a"),
                                        span(InlineKind.TEXT, "b"),
                                        span(InlineKind.BOLD, "c")),
                                paragraph(span(InlineKind.BOLD, "Strata"), span(InlineKind.TEXT, "는 설정 파일을 읽는 도구예요."))),
                        List.of()),
                new DetailSectionView(
                        DETAIL_ANCHOR + ":2",
                        "2",
                        "어떻게 쓰나요",
                        List.of(paragraph(
                                span(InlineKind.TEXT, "설치는 "),
                                span(InlineKind.CODE, "pip install strata"),
                                span(InlineKind.TEXT, "예요."))),
                        List.of(
                                new FlowStepView("1", "설치", List.of(span(InlineKind.CODE, "pip install strata"))),
                                new FlowStepView(
                                        "2",
                                        "설정",
                                        List.of(span(InlineKind.TEXT, "파일 하나를 "), span(InlineKind.BOLD, "고쳐요"))),
                                new FlowStepView("3", "실행", List.of(span(InlineKind.TEXT, "명령 한 줄이면 돼요."))))),
                new DetailSectionView(
                        DETAIL_ANCHOR + ":3",
                        "3",
                        "최근에 바뀐 점",
                        List.of(paragraph(span(InlineKind.TEXT, DETAIL_XSS))),
                        List.of())));
    }

    private static ParagraphView paragraph(InlineSpan... spans) {
        return new ParagraphView(List.of(spans));
    }

    private static InlineSpan span(InlineKind kind, String text) {
        return new InlineSpan(kind, text);
    }

    private static RepoCardView detailCard() {
        return card(1, "new/form", null, detailView());
    }

    static RepoCardView proseCard() {
        return card(2, "old/prose", "줄글 자세한 분석\n둘째 줄", null);
    }

    private static RepoCardView noDetailCard() {
        return card(3, "no/detail", null, null);
    }

    /** FE-034: 표정이 없는 카드. */
    private static RepoCardView noFaceCard() {
        return card(2, "no/face", null, null, null);
    }

    private static RepoCardView card(
            int rank, String fullName, @Nullable String detail, @Nullable DetailView detailView) {
        return card(rank, fullName, MoleFace.SURPRISED, detail, detailView);
    }

    private static RepoCardView card(
            int rank,
            String fullName,
            @Nullable MoleFace face,
            @Nullable String detail,
            @Nullable DetailView detailView) {
        String anchor = fullName.replace("/", "--");
        return new RepoCardView(
                CardKind.FULL,
                fullName,
                "https://github.com/" + fullName,
                anchor,
                "https://gitjoop.test/archive/2026-11-25#" + anchor,
                "/repos/" + fullName,
                rank,
                rank + "위",
                null,
                null,
                face,
                null,
                "+1",
                "1",
                null,
                "hook " + fullName,
                null,
                "oneLiner " + fullName,
                null,
                null,
                null,
                null,
                detail,
                detailView);
    }

    private static RepoCardView xssCard() {
        return new RepoCardView(
                CardKind.FULL,
                "evil/repo",
                "https://github.com/evil/repo",
                "evil--repo",
                "https://gitjoop.test/archive/2026-11-25#evil--repo",
                "/repos/evil/repo",
                1,
                "1위",
                "▲1",
                RankTrend.UP,
                MoleFace.CHEERING,
                null,
                "+1",
                "1",
                "생긴 지 1일",
                "hook " + XSS,
                "label " + XSS,
                "oneLiner " + XSS,
                null,
                "easy " + XSS,
                "reason " + XSS,
                "evidence " + XSS,
                "detail " + XSS,
                null);
    }
}
