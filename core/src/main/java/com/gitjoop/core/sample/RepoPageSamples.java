package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.DATE;
import static com.gitjoop.core.sample.SampleCommon.unknown;

import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.format.InlineMarks;
import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.view.DescriptionChangeView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.LatestDetailView;
import com.gitjoop.core.view.LatestIntroView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.ParagraphView;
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

    public static final List<String> SCENARIOS =
            List.of("repo", "repo-no-description", "repo-no-image", "repo-short-only", "repo-rewritten");

    private static final String OWNER = "acme";
    private static final String NAME = "turbo-lint";
    private static final String FULL_NAME = OWNER + "/" + NAME;
    private static final String ANCHOR = OWNER + "--" + NAME;
    private static final String FIRST_WRITTEN = "깃줍이 이 레포 설명을 처음 썼어요.";

    private final DigestSamples digests;

    public RepoPageSamples(String baseUrl) {
        this.digests = new DigestSamples(baseUrl);
    }

    public RepoPageView repoPage(String scenario) {
        return switch (scenario) {
            case "repo" -> repo();
            case "repo-no-description" -> noDescription();
            case "repo-no-image" -> noImage();
            case "repo-short-only" -> shortOnly();
            case "repo-rewritten" -> rewritten();
            default -> throw unknown("repo", scenario);
        };
    }

    public RepoPageView repo() {
        return page(
                image(),
                "저장할 때마다 코드의 실수를 바로 알려 주는 린터예요.",
                "개발 도구",
                description(),
                List.of(new DescriptionChangeView("2026년 11월 20일", FIRST_WRITTEN)),
                latest(),
                fullLog());
    }

    public RepoPageView noDescription() {
        RepoCardView card = latestCard();
        return page(image(), card.oneLiner(), null, null, List.of(), latest(), fullLog());
    }

    public RepoPageView noImage() {
        return page(
                null,
                "저장할 때마다 코드의 실수를 바로 알려 주는 린터예요.",
                "개발 도구",
                description(),
                List.of(new DescriptionChangeView("2026년 11월 20일", FIRST_WRITTEN)),
                latest(),
                fullLog());
    }

    public RepoPageView shortOnly() {
        return page(
                null,
                null,
                null,
                null,
                List.of(),
                null,
                List.of(log(DATE, 6, MoleFace.RELIEVED, null), log(DATE.minusDays(3), 9, MoleFace.SURPRISED, null)));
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
                fullLog());
    }

    private RepoPageView page(
            @Nullable RepoImageView image,
            @Nullable String summary,
            @Nullable String categoryLabel,
            @Nullable RepoDescriptionView description,
            List<DescriptionChangeView> changes,
            @Nullable LatestIntroView latest,
            List<IntroLogView> log) {
        String firstUrl = log.getLast().dayUrl();
        LocalDate first = LocalDate.parse(firstUrl.substring("/archive/".length(), firstUrl.indexOf('#')));
        return new RepoPageView(
                FULL_NAME,
                OWNER,
                NAME,
                "https://github.com/" + FULL_NAME,
                DisplayText.tile(OWNER),
                image,
                latest == null ? summary : latest.card().hook(),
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
                        description == null ? null : "2026년 11월 20일"),
                changes,
                latest == null ? null : latestDetail(latest),
                latest,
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

    private LatestIntroView latest() {
        return new LatestIntroView(
                latestCard(), "11월 25일 1위로 소개할 때 쓴 글이라 지금과 다를 수 있어요.", dayUrl(DATE), "11월 25일 소개 전체 보기 →");
    }

    private static LatestDetailView latestDetail(LatestIntroView latest) {
        return new LatestDetailView("2026년 11월 25일 1위로 소개", latest.dayUrl(), latest.dayLinkLabel(), latest.card());
    }

    private List<IntroLogView> fullLog() {
        return List.of(
                log(DATE, 1, MoleFace.CHEERING, latestCard().reason()),
                log(DATE.minusDays(2), 3, MoleFace.RELIEVED, "11/10 이후 2번째로 탑10에 돌아왔어요."),
                log(DATE.minusDays(3), 6, MoleFace.RELIEVED, null),
                log(DATE.minusDays(5), 7, MoleFace.SURPRISED, "처음 탑10에 들어온 날이에요."));
    }

    private static IntroLogView log(LocalDate date, int rank, MoleFace face, @Nullable String line) {
        return new IntroLogView(
                DisplayText.fullDateLabel(date), DisplayText.rankLabel(rank), face, line, line == null, dayUrl(date));
    }

    private static String dayUrl(LocalDate date) {
        return "/archive/" + date + "#" + ANCHOR;
    }
}
