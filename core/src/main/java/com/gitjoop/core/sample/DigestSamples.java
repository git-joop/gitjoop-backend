package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.DATE;
import static com.gitjoop.core.sample.SampleCommon.unknown;
import static com.gitjoop.core.sample.SampleCommon.withDetailView;

import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.StayLineView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class DigestSamples {

    private final String baseUrl;

    public DigestSamples(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public DigestView digestFull() {
        return digest(false, fullNew(), fullStay());
    }

    public DigestView digestPreview() {
        return digest(true, fullNew(), fullStay());
    }

    public DigestView digestSmall() {
        return digest(false, smallNew(), smallStay());
    }

    public DigestView digestEmptyHanded() {
        return digest(false, List.of(), emptyHandedStay());
    }

    public DigestView digest(String scenario) {
        return switch (scenario) {
            case "full" -> digestFull();
            case "preview" -> digestPreview();
            case "small" -> digestSmall();
            case "empty-handed" -> digestEmptyHanded();
            default -> throw unknown("digest", scenario);
        };
    }

    public @Nullable DigestView home(String scenario) {
        return switch (scenario) {
            case "latest" -> digestFull();
            case "none" -> null;
            default -> throw unknown("W1", scenario);
        };
    }

    private List<RepoCardView> fullNew() {
        return List.of(
                withDetailView(
                        full(
                                1,
                                "▲12",
                                RankTrend.UP,
                                MoleFace.CHEERING,
                                "+3,412",
                                "45.2k",
                                "4년 차",
                                "acme/turbo-lint",
                                "4년 차 린터가 하루 만에 1위로 올라섰어요",
                                "코드를 저장할 때마다 실수를 알려 주는 도구예요.",
                                "글을 쓰면 맞춤법 검사기가 빨간 줄을 그어 주듯, 코드에도 줄을 그어 줘요.",
                                "어제 v2.0이 나오면서 검사 속도가 10배 빨라졌어요.",
                                "v2.0.0 릴리스 (11/24), README 업데이트",
                                null),
                        turboLintDetail()),
                returned(
                        3,
                        null,
                        null,
                        "+1,120",
                        "12.4k",
                        "2년 차",
                        "team/doc-gen",
                        "v3.0에서 한국어 검색이 붙었어요",
                        "코드 주석으로 문서 사이트를 만들어 주는 도구예요.",
                        "11/10 이후 2번째로 탑10에 돌아왔어요.",
                        "마지막 소개 뒤 v3.0이 나오면서 한국어 검색을 지원하기 시작했어요.",
                        "v3.0.0 릴리스 (11/23), CHANGELOG 업데이트"),
                returned(
                        5,
                        "▲6",
                        RankTrend.UP,
                        "+760",
                        "20.0k",
                        "3년 차",
                        "web/fast-router",
                        null,
                        "웹 화면 사이를 오가는 길을 정해 주는 도구예요.",
                        "10/30 이후 3번째로 탑10에 돌아왔어요. 이번에 돌아온 이유는 확인하지 못했어요.",
                        null,
                        null),
                shortLine(8, null, null, MoleFace.SURPRISED, null, "+640", "1,250", "생긴 지 12일", "maker/pixel-art"));
    }

    private List<Stay> fullStay() {
        return List.of(
                new Stay(
                        2,
                        "bigcorp/fast-db",
                        "▼1",
                        RankTrend.DOWN,
                        "+2,812",
                        "88.1k",
                        "5년 차",
                        "4일째",
                        "1위→2위",
                        "v2.1.0 릴리스"),
                new Stay(4, "solo/tiny-ui", "–", RankTrend.SAME, "+980", "3,321", "1년 차", "2일째", "순위 그대로", null),
                new Stay(6, "classic/steady", null, null, "+2,104", "88.1k", "6년 차", "6일째", null, null),
                new Stay(7, "data/csv-kit", "▲2", RankTrend.UP, "+520", "9,999", "7개월 차", "3일째", "9위→7위", null),
                new Stay(
                        9,
                        "giant/framework",
                        "▼1",
                        RankTrend.DOWN,
                        "+410",
                        "1000.0k",
                        "9년 차",
                        "5일째",
                        "8위→9위",
                        "v10.0.0 릴리스"),
                new Stay(
                        10,
                        "newbie/ai-review",
                        "▼3",
                        RankTrend.DOWN,
                        "+380",
                        "5,678",
                        "생긴 지 6일",
                        "2일째",
                        "7위→10위",
                        null));
    }

    private List<RepoCardView> smallNew() {
        return List.of(
                full(
                        1,
                        "▲11",
                        RankTrend.UP,
                        MoleFace.CHEERING,
                        "+1,234",
                        "5,678",
                        "생긴 지 6일",
                        "newbie/ai-review",
                        "생긴 지 6일 된 신인이 단숨에 1위로",
                        "터미널에서 AI에게 코드 리뷰를 맡기는 도구예요.",
                        "동료에게 리뷰를 부탁하듯, 명령 한 줄로 AI가 바뀐 코드를 읽고 의견을 줘요.",
                        null,
                        null,
                        "README에 따르면 사내에서 1년 동안 쓰던 도구를 공개했어요."),
                shortLine(3, "▲9", RankTrend.UP, MoleFace.SURPRISED, null, "+1,120", "12.4k", "2년 차", "team/doc-gen"),
                shortLine(
                        6,
                        null,
                        null,
                        MoleFace.RELIEVED,
                        DisplayText.ENTRY_TAG_RETURNED,
                        "+760",
                        "20.0k",
                        "3년 차",
                        "web/fast-router"),
                shortLine(8, null, null, MoleFace.SURPRISED, null, "+640", "1,250", "생긴 지 12일", "maker/pixel-art"));
    }

    private List<Stay> smallStay() {
        return List.of(
                new Stay(2, "acme/turbo-lint", "▼1", RankTrend.DOWN, "+3,412", "45.2k", "4년 차", "2일째", "1위→2위", null),
                new Stay(
                        4,
                        "bigcorp/fast-db",
                        "▼2",
                        RankTrend.DOWN,
                        "+2,812",
                        "88.1k",
                        "5년 차",
                        "5일째",
                        "2위→4위",
                        "v2.1.0 릴리스"),
                new Stay(5, "solo/tiny-ui", "–", RankTrend.SAME, "+980", "3,321", "1년 차", "3일째", "순위 그대로", null),
                new Stay(7, "classic/steady", null, null, "+2,104", "88.1k", "6년 차", "7일째", null, null),
                new Stay(9, "data/csv-kit", "▼2", RankTrend.DOWN, "+520", "9,999", "7개월 차", "4일째", "7위→9위", null),
                new Stay(
                        10, "giant/framework", "▼1", RankTrend.DOWN, "+410", "1000.0k", "9년 차", "6일째", "9위→10위", null));
    }

    private List<Stay> emptyHandedStay() {
        return List.of(
                new Stay(1, "acme/turbo-lint", "–", RankTrend.SAME, "+3,012", "48.6k", "4년 차", "3일째", "순위 그대로", null),
                new Stay(
                        2,
                        "bigcorp/fast-db",
                        "▲2",
                        RankTrend.UP,
                        "+2,512",
                        "90.6k",
                        "5년 차",
                        "6일째",
                        "4위→2위",
                        "v2.2.0 릴리스"),
                new Stay(3, "team/doc-gen", "–", RankTrend.SAME, "+1,020", "13.4k", "2년 차", "2일째", "순위 그대로", null),
                new Stay(4, "solo/tiny-ui", "▲1", RankTrend.UP, "+880", "4,301", "1년 차", "4일째", "5위→4위", null),
                new Stay(5, "web/fast-router", "–", RankTrend.SAME, "+700", "20.8k", "3년 차", "2일째", "순위 그대로", null),
                new Stay(6, "classic/steady", "▲1", RankTrend.UP, "+1,904", "90.2k", "6년 차", "8일째", "7위→6위", null),
                new Stay(7, "maker/pixel-art", "▲1", RankTrend.UP, "+600", "1,890", "생긴 지 13일", "2일째", "8위→7위", null),
                new Stay(8, "data/csv-kit", "▲1", RankTrend.UP, "+480", "10.5k", "7개월 차", "5일째", "9위→8위", null),
                new Stay(9, "giant/framework", "▲1", RankTrend.UP, "+400", "1000.4k", "9년 차", "7일째", "10위→9위", null),
                new Stay(10, "newbie/ai-review", null, null, "+350", "6,028", "생긴 지 7일", "3일째", null, null));
    }

    private DigestView digest(boolean preview, List<RepoCardView> newRepos, List<Stay> stays) {
        List<StayLineView> stayRepos = stays.stream().map(this::line).toList();
        List<RepoCardView> top10 = new ArrayList<>(
                newRepos.stream().map(DigestAssembler::top10Card).toList());
        stays.stream().map(this::stayCard).forEach(top10::add);
        top10.sort(Comparator.comparingInt(RepoCardView::rank));
        int newCount = newRepos.size();
        String head = "[깃줍] 11/25 ";
        return new DigestView(
                DATE,
                "11월 25일 (수)",
                "11/25",
                preview,
                newCount > 0 ? head + "오늘 주운 레포 " + newCount + "개" : head + "오늘은 새 레포가 없어요",
                newCount > 0 ? preheader(newRepos.getFirst()) : "오늘 탑10은 모두 계속 있던 레포예요",
                newCount,
                newCount > 0 ? "오늘 주운 레포 " + newCount + "개" : "오늘은 새 레포가 없어요",
                newRepos,
                stayRepos,
                newCount == 0 && !stayRepos.isEmpty() ? MoleFace.EMPTY_HANDED : null,
                baseUrl + "/archive/dates",
                baseUrl + "/archive/" + DATE,
                top10.size(),
                List.copyOf(top10));
    }

    private static String preheader(RepoCardView top) {
        return top.hook() == null ? "오늘의 새 레포: " + top.fullName() : top.hook();
    }

    private StayLineView line(Stay s) {
        String anchorId = s.fullName().replace("/", "--");
        return new StayLineView(
                s.fullName(),
                "https://github.com/" + s.fullName(),
                anchorId,
                baseUrl + "/archive/" + DATE + "#" + anchorId,
                s.rank(),
                s.rank() + "위",
                s.dayLabel(),
                s.rankMove(),
                s.releaseLabel());
    }

    private RepoCardView stayCard(Stay s) {
        return shortLine(
                s.rank(), s.rankChange(), s.trend(), null, null, s.todayStars(), s.totalStars(), s.age(), s.fullName());
    }

    private RepoCardView full(
            int rank,
            @Nullable String rankChange,
            @Nullable RankTrend trend,
            MoleFace face,
            @Nullable String todayStars,
            @Nullable String totalStars,
            @Nullable String age,
            String fullName,
            @Nullable String hook,
            @Nullable String oneLiner,
            @Nullable String easy,
            @Nullable String reason,
            @Nullable String evidence,
            @Nullable String detail) {
        return card(
                CardKind.FULL,
                rank,
                rankChange,
                trend,
                face,
                null,
                todayStars,
                totalStars,
                age,
                fullName,
                new Texts(hook, oneLiner, null, easy, reason, evidence, detail));
    }

    private RepoCardView returned(
            int rank,
            @Nullable String rankChange,
            @Nullable RankTrend trend,
            @Nullable String todayStars,
            @Nullable String totalStars,
            @Nullable String age,
            String fullName,
            @Nullable String hook,
            @Nullable String oneLiner,
            String returnNote,
            @Nullable String reason,
            @Nullable String evidence) {
        return card(
                CardKind.RETURN,
                rank,
                rankChange,
                trend,
                rank == 1 ? MoleFace.CHEERING : MoleFace.RELIEVED,
                DisplayText.ENTRY_TAG_RETURNED,
                todayStars,
                totalStars,
                age,
                fullName,
                new Texts(hook, oneLiner, returnNote, null, reason, evidence, null));
    }

    private RepoCardView shortLine(
            int rank,
            @Nullable String rankChange,
            @Nullable RankTrend trend,
            @Nullable MoleFace face,
            @Nullable String entryTag,
            @Nullable String todayStars,
            @Nullable String totalStars,
            @Nullable String age,
            String fullName) {
        return card(
                CardKind.SHORT,
                rank,
                rankChange,
                trend,
                face,
                entryTag,
                todayStars,
                totalStars,
                age,
                fullName,
                new Texts(null, null, null, null, null, null, null));
    }

    private RepoCardView card(
            CardKind kind,
            int rank,
            @Nullable String rankChange,
            @Nullable RankTrend trend,
            @Nullable MoleFace face,
            @Nullable String entryTag,
            @Nullable String todayStars,
            @Nullable String totalStars,
            @Nullable String age,
            String fullName,
            Texts t) {
        String anchorId = fullName.replace("/", "--");
        return new RepoCardView(
                kind,
                fullName,
                "https://github.com/" + fullName,
                anchorId,
                baseUrl + "/archive/" + DATE + "#" + anchorId,
                "/repos/" + fullName,
                rank,
                rank + "위",
                rankChange,
                trend,
                face,
                entryTag,
                todayStars,
                totalStars,
                age,
                t.hook(),
                t.oneLiner(),
                t.returnNote(),
                t.easy(),
                t.reason(),
                t.evidence(),
                t.detail(),
                null);
    }

    private record Texts(
            @Nullable String hook,
            @Nullable String oneLiner,
            @Nullable String returnNote,
            @Nullable String easy,
            @Nullable String reason,
            @Nullable String evidence,
            @Nullable String detail) {}

    private record Stay(
            int rank,
            String fullName,
            @Nullable String rankChange,
            @Nullable RankTrend trend,
            String todayStars,
            String totalStars,
            String age,
            String dayLabel,
            @Nullable String rankMove,
            @Nullable String releaseLabel) {}

    private static DetailDoc turboLintDetail() {
        return new DetailDoc(List.of(
                new DetailDoc.Section(
                        "어떤 프로젝트인가요",
                        List.of("**turbo-lint**는 코드를 저장할 때마다 실수를 찾아 주는 린터예요.", "설정 파일 없이 `turbo-lint .` 한 줄로 바로 검사해요."),
                        null),
                new DetailDoc.Section(
                        "어떻게 쓰나요",
                        List.of("설치부터 결과 확인까지 네 단계예요. README의 <b>태그 글자</b>는 꾸밈 없이 글자 그대로 보여요."),
                        List.of(
                                new DetailDoc.FlowStep("패키지 설치", "`npm i -D turbo-lint`로 설치해요"),
                                new DetailDoc.FlowStep("규칙 파일 쓰기", "필요하면 `turbo.json`에 규칙을 적어요"),
                                new DetailDoc.FlowStep("폴더 검사 실행", "`turbo-lint .`으로 폴더 전체를 검사해요"),
                                new DetailDoc.FlowStep("자동 고치기", "**--fix**를 붙이면 고칠 수 있는 것은 바로 고쳐요"))),
                new DetailDoc.Section("무엇이 들어 있나요", List.of("기본 규칙 **120개**와 편집기 확장, CI용 명령이 함께 들어 있어요."), null),
                new DetailDoc.Section("최근에 바뀐 점", List.of("**v2.0**에서 검사 엔진을 새로 써서 검사 속도가 10배 빨라졌어요."), null),
                new DetailDoc.Section(
                        "알아 둘 점", List.of("v1의 `.turborc` 설정 파일은 v2에서 읽지 않으니 `turbo.json`으로 옮겨야 해요."), null)));
    }
}
