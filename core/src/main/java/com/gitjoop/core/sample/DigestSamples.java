package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.DATE;
import static com.gitjoop.core.sample.SampleCommon.unknown;
import static com.gitjoop.core.sample.SampleCommon.withDetailView;

import com.gitjoop.core.digest.RepoLinks;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoLinkView;
import com.gitjoop.core.view.StayLineView;
import java.time.LocalDate;
import java.util.ArrayList;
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
            case "older" -> digestSmall();
            case "no-sample" -> digest(false, noEasyNew(), fullStay());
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
                                "+3,412",
                                "45.2k",
                                "4년 차",
                                "acme/turbo-lint",
                                "코드를 저장할 때마다 실수를 바로 짚어 줘요",
                                "코드 실수 잡는 검사기",
                                "코드를 저장할 때마다 실수를 알려 주는 도구예요.",
                                "글을 쓰면 맞춤법 검사기가 빨간 줄을 그어 주듯, 코드에도 줄을 그어 줘요.\n\n"
                                        + "저장할 때마다 바로 알려 주니 나중에 한꺼번에 고치지 않아도 돼요.",
                                "어제 v2.0이 나오면서 검사 속도가 10배 빨라졌어요.",
                                "v2.0.0 릴리스 (11/24), README 업데이트",
                                null),
                        turboLintDetail(),
                        DATE),
                returned(
                        3,
                        null,
                        null,
                        "+1,120",
                        "12.4k",
                        "2년 차",
                        "team/doc-gen",
                        "v3.0에서 한국어 검색이 붙었어요",
                        "주석으로 만드는 문서 사이트",
                        "코드 주석으로 문서 사이트를 만들어 주는 도구예요.",
                        "11/10 이후 2번째로 탑10에 돌아왔어요.",
                        "마지막 소개 뒤 v3.0이 나오면서 한국어 검색을 지원하기 시작했어요.",
                        "v3.0.0 릴리스 (11/23), CHANGELOG 업데이트",
                        LocalDate.of(2026, 11, 10)),
                returned(
                        5,
                        "▲6",
                        RankTrend.UP,
                        "+760",
                        "20.0k",
                        "3년 차",
                        "web/fast-router",
                        null,
                        null,
                        "웹 화면 사이를 오가는 길을 정해 주는 도구예요.",
                        "10/30 이후 3번째로 탑10에 돌아왔어요. 이번에 돌아온 이유는 확인하지 못했어요.",
                        null,
                        null,
                        LocalDate.of(2026, 10, 30)),
                shortLine(8, null, null, null, "+640", "1,250", "생긴 지 12일", "maker/pixel-art"));
    }

    private List<RepoCardView> noEasyNew() {
        List<RepoCardView> cards = new ArrayList<>(fullNew());
        cards.set(0, shortLine(1, "▲12", RankTrend.UP, null, "+3,412", "45.2k", "4년 차", "acme/turbo-lint"));
        return List.copyOf(cards);
    }

    private List<Stay> fullStay() {
        return List.of(
                new Stay(
                        2,
                        "bigcorp/fast-db",
                        "4일째",
                        "1위→2위",
                        "v2.1.0 릴리스",
                        "데이터가 많아도 검색 결과가 바로 나와요",
                        detailLink("bigcorp/fast-db", DATE.minusDays(3))),
                new Stay(
                        4,
                        "solo/tiny-ui",
                        "2일째",
                        "순위 그대로",
                        null,
                        "버튼과 입력 칸을 바로 가져다 쓸 수 있어요",
                        detailLink("solo/tiny-ui", DATE.minusDays(1))),
                new Stay(
                        6,
                        "classic/steady",
                        "6일째",
                        null,
                        null,
                        "오래 켜 두어도 느려지지 않는 작업 관리 도구예요.",
                        repoLink("classic/steady")),
                new Stay(
                        7,
                        "data/csv-kit",
                        "3일째",
                        "9위→7위",
                        null,
                        "표 파일을 열지 않고도 원하는 줄만 뽑아 줘요",
                        detailLink("data/csv-kit", DATE.minusDays(2))),
                new Stay(
                        9,
                        "giant/framework",
                        "5일째",
                        "8위→9위",
                        "v10.0.0 릴리스",
                        "사람이 몰려도 멈추지 않는 웹 서비스를 만들어 줘요",
                        detailLink("giant/framework", DATE.minusDays(4))),
                new Stay(10, "newbie/ai-review", "2일째", "7위→10위", null, null, repoLink("newbie/ai-review")));
    }

    private List<RepoCardView> smallNew() {
        return List.of(
                full(
                        1,
                        "▲11",
                        RankTrend.UP,
                        "+1,234",
                        "5,678",
                        "생긴 지 6일",
                        "newbie/ai-review",
                        "코드 리뷰를 AI에게 맡길 수 있어요",
                        null,
                        "터미널에서 AI에게 코드 리뷰를 맡기는 도구예요.",
                        "동료에게 리뷰를 부탁하듯, 명령 한 줄로 AI가 바뀐 코드를 읽고 의견을 줘요.",
                        null,
                        null,
                        "README에 따르면 사내에서 1년 동안 쓰던 도구를 공개했어요."),
                shortLine(3, "▲9", RankTrend.UP, null, "+1,120", "12.4k", "2년 차", "team/doc-gen"),
                shortLine(6, null, null, DisplayText.ENTRY_TAG_RETURNED, "+760", "20.0k", "3년 차", "web/fast-router"),
                shortLine(8, null, null, null, "+640", "1,250", "생긴 지 12일", "maker/pixel-art"));
    }

    private List<Stay> smallStay() {
        return List.of(
                new Stay(
                        2,
                        "acme/turbo-lint",
                        "2일째",
                        "1위→2위",
                        null,
                        "코드를 저장할 때마다 실수를 바로 짚어 줘요",
                        detailLink("acme/turbo-lint", DATE.minusDays(1))),
                new Stay(
                        4,
                        "bigcorp/fast-db",
                        "5일째",
                        "2위→4위",
                        "v2.1.0 릴리스",
                        "데이터가 많아도 검색 결과가 바로 나와요",
                        detailLink("bigcorp/fast-db", DATE.minusDays(4))),
                new Stay(
                        5,
                        "solo/tiny-ui",
                        "3일째",
                        "순위 그대로",
                        null,
                        "버튼과 입력 칸을 바로 가져다 쓸 수 있어요",
                        detailLink("solo/tiny-ui", DATE.minusDays(2))),
                new Stay(7, "classic/steady", "7일째", null, null, null, null),
                new Stay(
                        9,
                        "data/csv-kit",
                        "4일째",
                        "7위→9위",
                        null,
                        "표 파일을 열지 않고도 원하는 줄만 뽑아 줘요",
                        detailLink("data/csv-kit", DATE.minusDays(3))),
                new Stay(
                        10,
                        "giant/framework",
                        "6일째",
                        "9위→10위",
                        null,
                        "사람이 몰려도 멈추지 않는 웹 서비스를 만들어 줘요",
                        detailLink("giant/framework", DATE.minusDays(5))));
    }

    private List<Stay> emptyHandedStay() {
        return List.of(
                new Stay(
                        1,
                        "acme/turbo-lint",
                        "3일째",
                        "순위 그대로",
                        null,
                        "코드를 저장할 때마다 실수를 바로 짚어 줘요",
                        detailLink("acme/turbo-lint", DATE.minusDays(2))),
                new Stay(
                        2,
                        "bigcorp/fast-db",
                        "6일째",
                        "4위→2위",
                        "v2.2.0 릴리스",
                        "데이터가 많아도 검색 결과가 바로 나와요",
                        detailLink("bigcorp/fast-db", DATE.minusDays(5))),
                new Stay(
                        3,
                        "team/doc-gen",
                        "2일째",
                        "순위 그대로",
                        null,
                        "코드 주석만 써 두면 문서 사이트가 생겨요",
                        detailLink("team/doc-gen", DATE.minusDays(1))),
                new Stay(
                        4,
                        "solo/tiny-ui",
                        "4일째",
                        "5위→4위",
                        null,
                        "버튼과 입력 칸을 바로 가져다 쓸 수 있어요",
                        detailLink("solo/tiny-ui", DATE.minusDays(3))),
                new Stay(
                        5,
                        "web/fast-router",
                        "2일째",
                        "순위 그대로",
                        null,
                        "웹 화면 사이를 기다리지 않고 오갈 수 있어요",
                        detailLink("web/fast-router", DATE.minusDays(1))),
                new Stay(
                        6,
                        "classic/steady",
                        "8일째",
                        "7위→6위",
                        null,
                        "오래 켜 두어도 느려지지 않는 작업 관리 도구예요.",
                        repoLink("classic/steady")),
                new Stay(
                        7,
                        "maker/pixel-art",
                        "2일째",
                        "8위→7위",
                        null,
                        "작은 점을 찍어 그림을 그리는 도구예요.",
                        repoLink("maker/pixel-art")),
                new Stay(
                        8,
                        "data/csv-kit",
                        "5일째",
                        "9위→8위",
                        null,
                        "표 파일을 열지 않고도 원하는 줄만 뽑아 줘요",
                        detailLink("data/csv-kit", DATE.minusDays(4))),
                new Stay(
                        9,
                        "giant/framework",
                        "7일째",
                        "10위→9위",
                        null,
                        "사람이 몰려도 멈추지 않는 웹 서비스를 만들어 줘요",
                        detailLink("giant/framework", DATE.minusDays(6))),
                new Stay(
                        10,
                        "newbie/ai-review",
                        "3일째",
                        null,
                        null,
                        "코드 리뷰를 AI에게 맡길 수 있어요",
                        detailLink("newbie/ai-review", DATE.minusDays(2))));
    }

    private DigestView digest(boolean preview, List<RepoCardView> newRepos, List<Stay> stays) {
        List<StayLineView> stayRepos = stays.stream().map(this::line).toList();
        int newCount = newRepos.size();
        String head = "[깃줍] 11/25 ";
        return new DigestView(
                DATE,
                "11월 25일 (수)",
                "11/25",
                preview,
                newCount > 0 ? head + "오늘 주운 저장소 " + newCount + "개" : head + "오늘은 새 저장소가 없어요",
                newCount > 0 ? preheader(newRepos.getFirst()) : "오늘 탑10은 모두 계속 있던 저장소예요",
                newCount,
                newCount > 0 ? "오늘 주운 저장소 " + newCount + "개" : "오늘은 새 저장소가 없어요",
                newRepos,
                stayRepos,
                newCount == 0 && !stayRepos.isEmpty() ? MoleFace.EMPTY_HANDED : null,
                baseUrl + "/archive/dates",
                baseUrl + "/archive/" + DATE);
    }

    private static String preheader(RepoCardView top) {
        return top.hook() == null ? "오늘의 새 저장소: " + top.fullName() : top.hook();
    }

    private StayLineView line(Stay s) {
        String anchorId = s.fullName().replace("/", "--");
        return new StayLineView(
                s.fullName(),
                "https://github.com/" + s.fullName(),
                anchorId,
                baseUrl + "/archive/" + DATE + "#" + anchorId,
                s.repoLink(),
                s.rank(),
                s.rank() + "위",
                s.dayLabel(),
                s.rankMove(),
                s.releaseLabel(),
                s.title());
    }

    private RepoLinkView detailLink(String fullName, LocalDate fullDate) {
        return RepoLinks.of(baseUrl, fullName, fullDate);
    }

    private RepoLinkView repoLink(String fullName) {
        return RepoLinks.of(baseUrl, fullName, null);
    }

    private RepoCardView full(
            int rank,
            @Nullable String rankChange,
            @Nullable RankTrend trend,
            @Nullable String todayStars,
            @Nullable String totalStars,
            @Nullable String age,
            String fullName,
            @Nullable String hook,
            @Nullable String label,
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
                null,
                todayStars,
                totalStars,
                age,
                fullName,
                DATE,
                new Texts(hook, label, oneLiner, null, easy, reason, evidence, detail));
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
            @Nullable String label,
            @Nullable String oneLiner,
            String returnNote,
            @Nullable String reason,
            @Nullable String evidence,
            LocalDate fullDate) {
        return card(
                CardKind.RETURN,
                rank,
                rankChange,
                trend,
                DisplayText.ENTRY_TAG_RETURNED,
                todayStars,
                totalStars,
                age,
                fullName,
                fullDate,
                new Texts(hook, label, oneLiner, returnNote, null, reason, evidence, null));
    }

    private RepoCardView shortLine(
            int rank,
            @Nullable String rankChange,
            @Nullable RankTrend trend,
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
                entryTag,
                todayStars,
                totalStars,
                age,
                fullName,
                null,
                new Texts(null, null, null, null, null, null, null, null));
    }

    private RepoCardView card(
            CardKind kind,
            int rank,
            @Nullable String rankChange,
            @Nullable RankTrend trend,
            @Nullable String entryTag,
            @Nullable String todayStars,
            @Nullable String totalStars,
            @Nullable String age,
            String fullName,
            @Nullable LocalDate fullDate,
            Texts t) {
        String anchorId = fullName.replace("/", "--");
        return new RepoCardView(
                kind,
                fullName,
                "https://github.com/" + fullName,
                anchorId,
                baseUrl + "/archive/" + DATE + "#" + anchorId,
                fullDate == null ? repoLink(fullName) : detailLink(fullName, fullDate),
                rank,
                rank + "위",
                rankChange,
                trend,
                rank == 1 ? MoleFace.CHEERING : null,
                entryTag,
                todayStars,
                totalStars,
                age,
                t.hook(),
                t.label(),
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
            @Nullable String label,
            @Nullable String oneLiner,
            @Nullable String returnNote,
            @Nullable String easy,
            @Nullable String reason,
            @Nullable String evidence,
            @Nullable String detail) {}

    private record Stay(
            int rank,
            String fullName,
            String dayLabel,
            @Nullable String rankMove,
            @Nullable String releaseLabel,
            @Nullable String title,
            @Nullable RepoLinkView repoLink) {}

    private static DetailDoc turboLintDetail() {
        return new DetailDoc(
                DetailDoc.PARAGRAPHS_AND_FLOW,
                List.of(
                        DetailDoc.Section.of(
                                "어떤 프로젝트인가요",
                                List.of(
                                        "**turbo-lint**는 코드를 저장할 때마다 실수를 찾아 주는 린터예요.",
                                        "설정 파일 없이 `turbo-lint .` 한 줄로 바로 검사해요."),
                                null),
                        DetailDoc.Section.of(
                                "어떻게 동작하나요",
                                List.of("저장부터 결과 표시까지 네 단계로 움직여요. README의 <b>태그 글자</b>는 꾸밈 없이 글자 그대로 보여요."),
                                List.of(
                                        new DetailDoc.FlowStep("저장 알아채기", "파일을 저장하면 **turbo-lint**가 바로 알아채요"),
                                        new DetailDoc.FlowStep("규칙 읽기", "기본 규칙에 `turbo.json`의 규칙을 더해요"),
                                        new DetailDoc.FlowStep("바뀐 파일 검사", "바뀐 파일만 골라 한꺼번에 검사해요"),
                                        new DetailDoc.FlowStep("고칠 곳 표시", "실수한 줄과 고칠 방법을 편집기에 보여 줘요"))),
                        DetailDoc.Section.of("무엇이 들어 있나요", List.of("기본 규칙 **120개**와 편집기 확장, CI용 명령이 함께 들어 있어요."), null),
                        DetailDoc.Section.of("최근에 바뀐 점", List.of("**v2.0**에서 검사 엔진을 새로 써서 검사 속도가 10배 빨라졌어요."), null),
                        DetailDoc.Section.of(
                                "알아 둘 점", List.of("v1의 `.turborc` 설정 파일은 v2에서 읽지 않으니 `turbo.json`으로 옮겨야 해요."), null)));
    }
}
