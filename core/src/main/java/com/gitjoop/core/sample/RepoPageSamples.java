package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.DATE;
import static com.gitjoop.core.sample.SampleCommon.unknown;
import static com.gitjoop.core.sample.SampleCommon.withDetailView;

import com.gitjoop.core.digest.DetailViews;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.format.InlineMarks;
import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DescriptionChangeView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.IntroArticleView;
import com.gitjoop.core.view.IntroDayView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.ParagraphView;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoDescriptionView;
import com.gitjoop.core.view.RepoImageView;
import com.gitjoop.core.view.RepoInfoView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SimilarRepoView;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class RepoPageSamples {

    public static final List<String> SCENARIOS = List.of(
            "repo",
            "repo-dated",
            "repo-no-description",
            "repo-no-image",
            "repo-short-only",
            "repo-rewritten",
            "repo-many-days",
            "repo-many-days-dated");

    private static final String OWNER = "acme";
    private static final String NAME = "turbo-lint";
    private static final String FULL_NAME = OWNER + "/" + NAME;
    private static final String ANCHOR = OWNER + "--" + NAME;
    private static final LocalDate EARLIER = DATE.minusDays(5);
    private static final List<LocalDate> TWO_DAYS = List.of(DATE, EARLIER);
    private static final List<LocalDate> MANY_DAYS = List.of(
            DATE,
            DATE.minusDays(8),
            DATE.minusDays(17),
            DATE.minusDays(26),
            DATE.minusDays(38),
            DATE.minusDays(51),
            DATE.minusDays(64));
    private static final String EARLIER_REASON = "첫 정식 버전이 나오면서 처음 탑10에 들어왔어요.";
    private static final String FIRST_WRITTEN = "깃줍이 이 레포 설명을 처음 썼어요.";

    private final String baseUrl;
    private final DigestSamples digests;

    public RepoPageSamples(String baseUrl) {
        this.baseUrl = baseUrl;
        this.digests = new DigestSamples(baseUrl);
    }

    public RepoPageView repoPage(String scenario) {
        return switch (scenario) {
            case "repo" -> repo();
            case "repo-dated" -> dated();
            case "repo-no-description" -> noDescription();
            case "repo-no-image" -> noImage();
            case "repo-short-only" -> shortOnly();
            case "repo-rewritten" -> rewritten();
            case "repo-many-days" -> manyDays();
            case "repo-many-days-dated" -> manyDaysDated();
            default -> throw unknown("repo", scenario);
        };
    }

    public RepoPageView repo() {
        return described(article(blocksCard(), DATE), introDays(TWO_DAYS, DATE), fullLog());
    }

    public RepoPageView dated() {
        return described(earlier(EARLIER), introDays(TWO_DAYS, EARLIER), fullLog());
    }

    public RepoPageView manyDays() {
        return described(article(blocksCard(), DATE), introDays(MANY_DAYS, DATE), manyDaysLog());
    }

    public RepoPageView manyDaysDated() {
        LocalDate oldest = MANY_DAYS.getLast();
        return described(earlier(oldest), introDays(MANY_DAYS, oldest), manyDaysLog());
    }

    private RepoPageView described(IntroArticleView intro, List<IntroDayView> introDays, List<IntroLogView> log) {
        return page(
                image(),
                "저장할 때마다 코드의 실수를 바로 알려 주는 린터예요.",
                "개발 도구",
                description(),
                List.of(new DescriptionChangeView(log.getLast().dateLabel(), FIRST_WRITTEN)),
                intro,
                introDays,
                log);
    }

    public RepoPageView noDescription() {
        RepoCardView card = latestCard();
        return page(image(), card.oneLiner(), null, null, List.of(), latest(), introDays(TWO_DAYS, DATE), fullLog());
    }

    public RepoPageView noImage() {
        return page(
                null,
                "저장할 때마다 코드의 실수를 바로 알려 주는 린터예요.",
                "개발 도구",
                description(),
                List.of(new DescriptionChangeView("2026년 11월 20일", FIRST_WRITTEN)),
                latest(),
                List.of(),
                singleFullLog());
    }

    public RepoPageView shortOnly() {
        return page(
                null,
                null,
                null,
                null,
                List.of(),
                null,
                List.of(),
                List.of(shortDay(DATE, 6, MoleFace.RELIEVED), shortDay(DATE.minusDays(3), 9, MoleFace.SURPRISED)));
    }

    public RepoPageView rewritten() {
        return page(
                image(),
                "저장할 때마다 코드의 실수를 바로 알려 주는 린터예요.",
                "개발 도구",
                description(),
                List.of(
                        new DescriptionChangeView("2026년 11월 25일", "v2.0에서 검사 속도가 10배 빨라진 내용을 더했어요."),
                        new DescriptionChangeView("2026년 11월 22일", "설명을 다시 썼어요"),
                        new DescriptionChangeView("2026년 11월 20일", FIRST_WRITTEN)),
                latest(),
                introDays(TWO_DAYS, DATE),
                fullLog());
    }

    private RepoPageView page(
            @Nullable RepoImageView image,
            @Nullable String summary,
            @Nullable String categoryLabel,
            @Nullable RepoDescriptionView description,
            List<DescriptionChangeView> changes,
            @Nullable IntroArticleView intro,
            List<IntroDayView> introDays,
            List<IntroLogView> log) {
        String firstUrl = log.getLast().dayUrl();
        LocalDate first = LocalDate.parse(firstUrl.substring("/archive/".length(), firstUrl.indexOf('#')));
        return new RepoPageView(
                FULL_NAME,
                OWNER,
                NAME,
                "https://github.com/" + FULL_NAME,
                image,
                intro == null ? summary : intro.card().hook(),
                summary,
                "TypeScript",
                LanguageTone.of("TypeScript"),
                categoryLabel,
                List.of("linter", "javascript", "typescript"),
                description,
                new RepoInfoView(
                        "45,299",
                        "2026년 11월 25일 기준",
                        "TypeScript",
                        "MIT",
                        DisplayText.fullDateLabel(first),
                        description == null ? null : DisplayText.fullDateLabel(first)),
                changes,
                intro,
                introDays,
                log,
                List.of(
                        new SimilarRepoView("biomejs/biome", "/repos/biomejs/biome", DisplayText.tile("biomejs")),
                        new SimilarRepoView("eslint/eslint", "/repos/eslint/eslint", DisplayText.tile("eslint")),
                        new SimilarRepoView(
                                "oxc-project/oxc", "/repos/oxc-project/oxc", DisplayText.tile("oxc-project"))));
    }

    private static RepoImageView image() {
        return new RepoImageView("/repo-images/1-0a1b2c3d.png", 1280, 640, FULL_NAME + " 레포 이미지");
    }

    private static RepoDescriptionView description() {
        return new RepoDescriptionView(
                List.of("저장할 때마다 바로 검사", "자동 고침 제안", "설정 파일 하나로 팀 규칙 공유"),
                paragraphs("**turbo-lint**는 자바스크립트·타입스크립트 코드의 실수를 찾아 주는 린터예요."),
                paragraphs("편집기가 파일을 저장하면 바뀐 부분만 다시 읽어 검사해요."),
                List.of(
                        new FlowStepView("1", "설치", InlineMarks.parse("`npm i -D turbo-lint`로 설치해요.")),
                        new FlowStepView("2", "설정", InlineMarks.parse("`turbo-lint init`이 설정 파일을 만들어요.")),
                        new FlowStepView("3", "검사", InlineMarks.parse("저장할 때마다 결과가 편집기에 떠요."))),
                paragraphs("코드 리뷰에서 같은 지적을 자주 하는 팀", "큰 저장소에서 린터가 느려 답답했던 사람"));
    }

    private static List<ParagraphView> paragraphs(String... texts) {
        return List.of(texts).stream()
                .map(t -> new ParagraphView(InlineMarks.parse(t)))
                .toList();
    }

    private RepoCardView latestCard() {
        return digests.digestFull().newRepos().getFirst();
    }

    private IntroArticleView latest() {
        return article(latestCard(), DATE);
    }

    private IntroArticleView earlier(LocalDate date) {
        return article(earlierCard(date), date);
    }

    private static IntroArticleView article(RepoCardView card, LocalDate date) {
        String day = DisplayText.monthDayLabel(date);
        return new IntroArticleView(
                card, DetailViews.easyParagraphs(card), day + " 소개", day + "에 쓴 글이에요.", dayUrl(date));
    }

    private RepoCardView blocksCard() {
        return withDetailView(
                latestCard(),
                new DetailDoc(
                        DetailDoc.BLOCKS,
                        List.of(
                                new DetailDoc.Section(
                                        "어떤 프로젝트인가요",
                                        List.of(new DetailDoc.Paragraph(
                                                "**turbo-lint**는 큰 저장소에서 느려지던 코드 검사를 빠르게 하려고 만든 린터예요."))),
                                new DetailDoc.Section(
                                        "저장하면 바로 검사해요",
                                        List.of(
                                                new DetailDoc.Paragraph("설치한 뒤 `turbo-lint .` 한 줄이면 검사를 시작해요."),
                                                new DetailDoc.Code("""
                                                        $ turbo-lint .
                                                        src/app.ts
                                                          12:5  쓰지 않는 변수 `count`
                                                          20:1  **빈 블록**"""),
                                                new DetailDoc.Paragraph("검사는 네 단계로 움직여요."),
                                                new DetailDoc.Flow(List.of(
                                                        new DetailDoc.FlowStep(
                                                                "저장 알아채기", "파일을 저장하면 **turbo-lint**가 바로 알아채요"),
                                                        new DetailDoc.FlowStep("규칙 읽기", "기본 규칙에 `turbo.json`의 규칙을 더해요"),
                                                        new DetailDoc.FlowStep("바뀐 파일 검사", "바뀐 파일만 골라 한꺼번에 검사해요"),
                                                        new DetailDoc.FlowStep(
                                                                "고칠 곳 표시", "실수한 줄과 고칠 방법을 편집기에 보여 줘요"))))),
                                new DetailDoc.Section(
                                        "바뀐 파일만 골라 봐요",
                                        List.of(
                                                new DetailDoc.Columns(
                                                        false,
                                                        "파일 하나를 고쳤을 때",
                                                        List.of(
                                                                new DetailDoc.Column(
                                                                        "전체 검사", List.of("파일 1,000개를 모두 읽어요", "약 30초")),
                                                                new DetailDoc.Column(
                                                                        "turbo-lint",
                                                                        List.of("바뀐 파일 **1개**만 읽어요", "약 0.1초"))),
                                                        "저장할 때마다 돌려도 기다리지 않아요."),
                                                new DetailDoc.Columns(
                                                        true,
                                                        null,
                                                        List.of(
                                                                new DetailDoc.Column("편집기", List.of("저장한 파일을 알려요")),
                                                                new DetailDoc.Column(
                                                                        "turbo-lint",
                                                                        List.of("`turbo.json` 규칙으로 검사해요")),
                                                                new DetailDoc.Column(
                                                                        "CI", List.of("같은 규칙으로 한 번 더 봐요"))),
                                                        null))),
                                new DetailDoc.Section(
                                        "이런 것도 돼요",
                                        List.of(new DetailDoc.Items(
                                                List.of("`--fix`로 간단한 실수를 바로 고쳐요", "규칙 파일 하나를 팀이 함께 써요")))),
                                new DetailDoc.Section(
                                        "최근에 바뀐 점",
                                        List.of(new DetailDoc.Release(
                                                "v2.0.0",
                                                LocalDate.of(2026, 11, 24),
                                                List.of("검사 엔진을 새로 써서 속도가 **10배** 빨라졌어요")))),
                                new DetailDoc.Section(
                                        "알아 둘 점",
                                        List.of(new DetailDoc.Items(
                                                List.of("v1의 `.turborc`는 읽지 않으니 `turbo.json`으로 옮겨야 해요")))))),
                DATE);
    }

    private RepoCardView earlierCard(LocalDate date) {
        return withDetailView(
                new RepoCardView(
                        CardKind.FULL,
                        FULL_NAME,
                        "https://github.com/" + FULL_NAME,
                        ANCHOR,
                        baseUrl + dayUrl(date),
                        null,
                        7,
                        DisplayText.rankLabel(7),
                        "▲5",
                        RankTrend.UP,
                        null,
                        null,
                        "+980",
                        "38.1k",
                        "4년 차",
                        "설정 없이 바로 쓰는 코드 검사기가 나왔어요",
                        "설정 없는 코드 검사기",
                        "설정 파일 없이 바로 쓸 수 있는 코드 검사 도구예요.",
                        null,
                        "새 가전을 사서 콘센트만 꽂으면 켜지듯, 설치하면 바로 코드를 검사해요.\n\n규칙을 고르는 일은 나중에 필요할 때 해도 돼요.",
                        EARLIER_REASON,
                        "v1.0.0 릴리스 (" + DisplayText.shortDateLabel(date.minusDays(1)) + ")",
                        null,
                        null),
                new DetailDoc(
                        DetailDoc.PARAGRAPHS_AND_FLOW,
                        List.of(
                                DetailDoc.Section.of(
                                        "어떤 프로젝트인가요",
                                        List.of("**turbo-lint**는 설정 없이 `turbo-lint .` 한 줄로 쓰는 린터예요."),
                                        null),
                                DetailDoc.Section.of("최근에 바뀐 점", List.of("**v1.0**에서 명령어 이름과 기본 규칙이 정해졌어요."), null))),
                date);
    }

    private static List<IntroDayView> introDays(List<LocalDate> days, LocalDate shown) {
        return days.stream()
                .map(d -> new IntroDayView(DisplayText.fullDateLabel(d), introUrl(d), d.equals(shown)))
                .toList();
    }

    private List<IntroLogView> fullLog() {
        return List.of(
                latestDay(),
                returnedDay(),
                shortDay(DATE.minusDays(3), 6, MoleFace.RELIEVED),
                fullDay(EARLIER, 7, MoleFace.SURPRISED, EARLIER_REASON));
    }

    private List<IntroLogView> manyDaysLog() {
        return List.of(
                latestDay(),
                fullDay(MANY_DAYS.get(1), 4, MoleFace.RELIEVED, "편집기에서 고칠 방법까지 바로 보여 줘요."),
                fullDay(MANY_DAYS.get(2), 8, MoleFace.RELIEVED, "바뀐 파일만 골라 검사할 수 있게 됐어요."),
                fullDay(MANY_DAYS.get(3), 5, MoleFace.RELIEVED, "간단한 실수를 스스로 고치는 기능이 생겼어요."),
                fullDay(MANY_DAYS.get(4), 9, MoleFace.RELIEVED, "타입스크립트 코드도 검사해요."),
                fullDay(MANY_DAYS.get(5), 6, MoleFace.RELIEVED, "규칙 파일 하나를 팀이 함께 쓸 수 있어요."),
                fullDay(MANY_DAYS.getLast(), 7, MoleFace.SURPRISED, EARLIER_REASON));
    }

    private List<IntroLogView> singleFullLog() {
        return List.of(
                latestDay(),
                returnedDay(),
                shortDay(DATE.minusDays(3), 6, MoleFace.RELIEVED),
                shortDay(EARLIER, 7, MoleFace.SURPRISED));
    }

    private IntroLogView latestDay() {
        return fullDay(DATE, 1, MoleFace.CHEERING, latestCard().reason());
    }

    private static IntroLogView returnedDay() {
        return log(DATE.minusDays(2), 3, MoleFace.RELIEVED, "11/10 이후 2번째로 탑10에 돌아왔어요.", null);
    }

    private static IntroLogView shortDay(LocalDate date, int rank, MoleFace face) {
        return log(date, rank, face, null, null);
    }

    private static IntroLogView fullDay(LocalDate date, int rank, MoleFace face, @Nullable String line) {
        return log(date, rank, face, line, introUrl(date));
    }

    private static IntroLogView log(
            LocalDate date, int rank, MoleFace face, @Nullable String line, @Nullable String introUrl) {
        return new IntroLogView(
                DisplayText.fullDateLabel(date),
                DisplayText.rankLabel(rank),
                face,
                line,
                line == null,
                dayUrl(date),
                introUrl);
    }

    private static String dayUrl(LocalDate date) {
        return "/archive/" + date + "#" + ANCHOR;
    }

    private static String introUrl(LocalDate date) {
        return "/repos/" + FULL_NAME + "?date=" + date;
    }
}
