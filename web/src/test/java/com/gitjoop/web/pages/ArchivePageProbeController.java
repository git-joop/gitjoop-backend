package com.gitjoop.web.pages;

import com.gitjoop.core.digest.DetailViews;
import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.HomeSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.CardKind;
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
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.ParagraphView;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoInfoView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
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
 * <p>DigestSamples에 없는 시나리오: digest {@code xss}(AI 글에 HTML이 섞인 날), {@code no-rows}(소개 행 0개), {@code long-release}(긴 릴리스 태그, FE-050), {@code detail}(자세한 분석
 * 새 형식·이전 줄글·없음 카드, FE-007), home {@code returned}·{@code no-reason}·{@code no-values}(FE-038), repo {@code prose-detail}(줄글 자세한 분석)·{@code no-meta}(별·언어·분류·토픽·라이선스
 * 없음)·{@code topics-only}(토픽만, FE-026)·{@code no-body}(이유도 자세한 분석도 없음)·{@code no-similar}·{@code description-only}(FE-036)·{@code new-detail}(새 형식 자세한 분석)·{@code xss-detail}·{@code digest-full}·{@code
 * digest-small}(그날 첫 카드가 가장 최근 소개, FE-046).
 */
@Controller
class ArchivePageProbeController {

    static final String PATH = "/_test/pages/";

    /** 띄어쓰기 없는 150자 태그. */
    static final String LONG_RELEASE = "a1".repeat(75) + " 릴리스";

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

    /**
     * W1 {@code latest}. {@code returned}: 소개 글이 3위의 다시 돌아온 레포, {@code no-reason}: 소개 글에 왜 주목받나요?가 없음, {@code
     * no-values}: 4~7위에 언어만·총 스타만·오늘만·아무것도 없음(FE-038).
     */
    private @Nullable HomePreviewView latest(String scenario) {
        HomePreviewView base = Objects.requireNonNull(homes.home("latest"));
        RepoCardView returned = samples.digestFull().newRepos().stream()
                .filter(card -> card.returned() && card.reason() != null)
                .findFirst()
                .orElseThrow();
        return switch (scenario) {
            case "returned" -> withHome(base, base.more(), returned, Objects.requireNonNull(returned.reason()));
            case "no-reason" -> withHome(base, base.more(), returned, null);
            case "no-values" ->
                new HomePreviewView(
                        base.boardTitle(),
                        base.dateLabel(),
                        base.pageUrl(),
                        base.board(),
                        List.of(
                                withValues(base.more().get(0), "Rust", null, null),
                                withValues(base.more().get(1), null, "71.2k", null),
                                withValues(base.more().get(2), null, null, "+753"),
                                withValues(base.more().get(3), null, null, null)),
                        null);
            default -> homes.home(scenario);
        };
    }

    private static HomePreviewView withHome(
            HomePreviewView base, List<HomeRepoView> more, RepoCardView card, @Nullable String reason) {
        HomeRepoView repo = base.board().stream()
                .filter(r -> r.rank() == card.rank())
                .findFirst()
                .orElseThrow();
        return new HomePreviewView(
                base.boardTitle(),
                base.dateLabel(),
                base.pageUrl(),
                base.board(),
                more,
                new HomeSampleView(repo, withEasyAndReason(card, "첫 문단이에요.\n\n둘째 문단이에요.", reason)));
    }

    private static HomeRepoView withValues(
            HomeRepoView r, @Nullable String language, @Nullable String totalStars, @Nullable String todayStars) {
        return new HomeRepoView(
                r.rank(),
                r.lead(),
                r.rankLabel(),
                r.mole(),
                r.moleAlt(),
                r.title(),
                r.detailUrl(),
                r.owner(),
                r.name(),
                r.githubUrl(),
                language,
                LanguageTone.of(language),
                totalStars,
                todayStars);
    }

    private static RepoCardView withEasyAndReason(RepoCardView c, String easy, @Nullable String reason) {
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
                easy,
                reason,
                c.evidenceText(),
                c.detail(),
                c.detailView());
    }

    private static RepoCardView withoutEvidence(RepoCardView c) {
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
                c.reason(),
                null,
                c.detail(),
                c.detailView());
    }

    private RepoPageView repo(String scenario) {
        RepoPageView base = repoPages.repoPage("repo");
        return switch (scenario) {
            case "prose-detail" -> proseDetailRepo(base);
            case "no-meta" -> withHead(base, withoutInfo(base.info()), null, null, List.of());
            case "new-detail" -> withIntroCard(base, detailCard());
            case "no-evidence" ->
                withIntroCard(
                        base,
                        withoutEvidence(Objects.requireNonNull(base.intro()).card()));
            case "empty-blocks" -> withIntroCard(base, card(1, "empty/blocks", null, emptyBlocks()));
            case "xss-detail" -> withIntroCard(base, xssCard());
            case "digest-full" ->
                withIntroCard(base, samples.digestFull().newRepos().getFirst());
            case "digest-small" ->
                withIntroCard(base, samples.digestSmall().newRepos().getFirst());
            case "no-body" ->
                withIntro(
                        base,
                        new IntroArticleView(
                                noDetailCard(),
                                noDetailCard().easyParagraphs(),
                                "소개",
                                "안내",
                                "/archive/2026-11-25#no--detail"));
            case "no-similar" -> withoutSimilar(base);
            case "description-only" -> withoutIntro(base);
            case "topics-only" -> withHead(base, base.info(), null, null, List.of("linter"));
            default -> repoPages.repoPage(scenario);
        };
    }

    /** FE-026: 가장 최근 자세한 분석 카드가 줄글({@code detailView == null}, {@code detail}만 있음)인 W10. */
    static RepoPageView proseDetailRepo(RepoPageView base) {
        return withIntroCard(base, proseCard());
    }

    private static RepoPageView withIntroCard(RepoPageView base, RepoCardView card) {
        IntroArticleView i = Objects.requireNonNull(base.intro());
        return withIntro(
                base,
                new IntroArticleView(card, DetailViews.easyParagraphs(card), i.dayLabel(), i.dayNote(), i.dayUrl()));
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
                r.intro(),
                r.introDays(),
                r.log(),
                r.similar());
    }

    /** BE-103: 별 수·언어·라이선스를 모르는 레포의 정보. */
    private static RepoInfoView withoutInfo(RepoInfoView i) {
        return new RepoInfoView(null, null, null, null, i.firstIntroLabel(), i.descriptionDateLabel());
    }

    /** FE-036: 비슷한 레포가 0개인 W10. */
    static RepoPageView withoutSimilar(RepoPageView r) {
        return new RepoPageView(
                r.fullName(),
                r.owner(),
                r.name(),
                r.githubUrl(),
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
                r.intro(),
                r.introDays(),
                r.log(),
                List.of());
    }

    /** FE-036: 전체 소개 없이 레포 설명만 있는 W10. 큰 제목이 한 문장 설명이다. */
    static RepoPageView withoutIntro(RepoPageView r) {
        return new RepoPageView(
                r.fullName(),
                r.owner(),
                r.name(),
                r.githubUrl(),
                r.image(),
                r.summary(),
                r.summary(),
                r.language(),
                r.languageTone(),
                r.categoryLabel(),
                r.topics(),
                r.description(),
                r.info(),
                r.changes(),
                null,
                List.of(),
                r.log(),
                r.similar());
    }

    private static RepoPageView withIntro(RepoPageView r, IntroArticleView intro) {
        return new RepoPageView(
                r.fullName(),
                r.owner(),
                r.name(),
                r.githubUrl(),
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
                intro,
                r.introDays(),
                r.log(),
                r.similar());
    }

    private DigestView digest(String scenario) {
        return switch (scenario) {
            case "xss" -> withNew(samples.digestFull(), List.of(xssCard(), xssReturnedCard()));
            case "one" ->
                withNew(samples.digestFull(), samples.digestFull().newRepos().subList(0, 1));
            case "no-lead" -> {
                List<RepoCardView> cards = samples.digestFull().newRepos();
                yield withNew(samples.digestFull(), cards.subList(1, cards.size()));
            }
            case "no-rows" -> withNew(samples.digestFull(), List.of());
            case "detail" -> withNew(samples.digestFull(), List.of(detailCard(), proseCard(), noDetailCard()));
            case "long-release" -> withRelease(samples.digestFull(), LONG_RELEASE);
            default -> samples.digest(scenario);
        };
    }

    /** 계속 있는 레포마다 릴리스 태그가 {@code label}인 날 (FE-050). */
    private static DigestView withRelease(DigestView d, String label) {
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                d.newCount(),
                d.countLabel(),
                d.newRepos(),
                d.stayRepos().stream()
                        .map(l -> new StayLineView(
                                l.fullName(),
                                l.githubUrl(),
                                l.anchorId(),
                                l.detailUrl(),
                                l.repoLink(),
                                l.rank(),
                                l.rankLabel(),
                                l.dayLabel(),
                                l.rankMove(),
                                label,
                                l.title()))
                        .toList(),
                d.emptyHandedFace(),
                d.archiveUrl(),
                d.pageUrl());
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

    static final String DETAIL_XSS = "<script>alert(1)</script>";

    /** FE-049 (04 §7.6): 블록 여섯 가지가 섞인 글. 셋째 소제목은 모든 자리에 HTML이 섞인 글자가 있다. */
    static DetailView detailView() {
        return new DetailView(
                2,
                List.of(
                        new DetailSectionView(
                                "어떤 프로젝트인가요",
                                List.of(
                                        text(paragraph(
                                                span(InlineKind.CODE, "a"),
                                                span(InlineKind.TEXT, "b"),
                                                span(InlineKind.BOLD, "c"))),
                                        code("  $ strata **run** `x`\n\n\tdone  <ok>"),
                                        text(paragraph(
                                                span(InlineKind.BOLD, "Strata"),
                                                span(InlineKind.TEXT, "는 설정 파일을 읽는 도구예요."))))),
                        new DetailSectionView(
                                "어떻게 쓰나요",
                                List.of(
                                        steps(
                                                new FlowStepView(
                                                        "1",
                                                        "설치",
                                                        List.of(span(InlineKind.CODE, "pip install strata"))),
                                                new FlowStepView(
                                                        "2",
                                                        "설정",
                                                        List.of(
                                                                span(InlineKind.TEXT, "파일 하나를 "),
                                                                span(InlineKind.BOLD, "고쳐요"))),
                                                new FlowStepView(
                                                        "3", "실행", List.of(span(InlineKind.TEXT, "명령 한 줄이면 돼요.")))),
                                        text(paragraph(span(InlineKind.TEXT, "흐름 뒤 문단"))),
                                        columns(new DetailColumnsView(
                                                false,
                                                paragraph(span(InlineKind.TEXT, "둘을 견주면")),
                                                List.of(column("전"), column("뒤")),
                                                paragraph(span(InlineKind.BOLD, "빨라요")))),
                                        columns(new DetailColumnsView(
                                                true, null, List.of(column("하나"), column("둘"), column("셋")), null)))),
                        new DetailSectionView(
                                "최근에 바뀐 점 " + DETAIL_XSS,
                                List.of(
                                        text(plain(DETAIL_XSS)),
                                        release(DETAIL_XSS, plain(DETAIL_XSS)),
                                        items(plain(DETAIL_XSS), paragraph(span(InlineKind.CODE, DETAIL_XSS))),
                                        steps(new FlowStepView(
                                                "1", DETAIL_XSS, List.of(span(InlineKind.TEXT, DETAIL_XSS)))),
                                        columns(new DetailColumnsView(
                                                true,
                                                plain(DETAIL_XSS),
                                                List.of(
                                                        new DetailColumnView(DETAIL_XSS, List.of(plain(DETAIL_XSS))),
                                                        column("둘")),
                                                plain(DETAIL_XSS))),
                                        code(DETAIL_XSS)))));
    }

    /** 단계나 칸이 빈 블록이 앞뒤 문단 사이에 낀 글. */
    static DetailView emptyBlocks() {
        return new DetailView(
                2,
                List.of(new DetailSectionView(
                        "빈 블록",
                        List.of(
                                text(plain("앞")),
                                steps(),
                                columns(new DetailColumnsView(true, plain("설명"), List.of(), plain("결과"))),
                                items(),
                                text(plain("뒤"))))));
    }

    private static DetailBlockView text(ParagraphView text) {
        return new DetailBlockView(text, null, List.of(), List.of(), null, null);
    }

    private static DetailBlockView items(ParagraphView... items) {
        return new DetailBlockView(null, null, List.of(items), List.of(), null, null);
    }

    private static DetailBlockView release(String label, ParagraphView... items) {
        return new DetailBlockView(null, label, List.of(items), List.of(), null, null);
    }

    private static DetailBlockView steps(FlowStepView... steps) {
        return new DetailBlockView(null, null, List.of(), List.of(steps), null, null);
    }

    private static DetailBlockView columns(DetailColumnsView columns) {
        return new DetailBlockView(null, null, List.of(), List.of(), columns, null);
    }

    private static DetailBlockView code(String code) {
        return new DetailBlockView(null, null, List.of(), List.of(), null, code);
    }

    private static DetailColumnView column(String name) {
        return new DetailColumnView(name, List.of(plain(name + " 첫 줄"), plain(name + " 둘째 줄")));
    }

    private static ParagraphView plain(String text) {
        return paragraph(span(InlineKind.TEXT, text));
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

    private static RepoCardView card(
            int rank, String fullName, @Nullable String detail, @Nullable DetailView detailView) {
        String anchor = fullName.replace("/", "--");
        return new RepoCardView(
                CardKind.FULL,
                fullName,
                "https://github.com/" + fullName,
                anchor,
                "https://gitjoop.test/archive/2026-11-25#" + anchor,
                null,
                rank,
                rank + "위",
                null,
                null,
                MoleFace.SURPRISED,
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
                null,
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
                null,
                null,
                "easy " + XSS,
                "reason " + XSS,
                "evidence " + XSS,
                "detail " + XSS,
                null);
    }

    /** 쉬운 설명이 없어 한 문장 설명이 나오는 다시 돌아온 소개. */
    private static RepoCardView xssReturnedCard() {
        return new RepoCardView(
                CardKind.RETURN,
                "evil/back",
                "https://github.com/evil/back",
                "evil--back",
                "https://gitjoop.test/archive/2026-11-25#evil--back",
                null,
                2,
                "2위",
                null,
                null,
                null,
                "다시 왔어요",
                "+1",
                "1",
                null,
                "hook " + XSS,
                null,
                "oneLiner " + XSS,
                "돌아온 안내",
                null,
                null,
                null,
                null,
                null);
    }
}
