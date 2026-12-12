package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.DATE;
import static com.gitjoop.core.sample.SampleCommon.unknown;
import static com.gitjoop.core.sample.SampleCommon.withDetailView;
import static com.gitjoop.core.sample.SampleCommon.withoutPreviousRank;

import com.gitjoop.core.digest.DetailViews;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class DigestSamples {

    private final String baseUrl;

    public DigestSamples(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public DigestView digestFull() {
        return digest(false, fullDay());
    }

    public DigestView digestPreview() {
        return digest(true, fullDay());
    }

    public DigestView digestSmall() {
        return digest(false, smallDay());
    }

    public DigestView digestFirstDay() {
        return digest(false, firstDay());
    }

    public DigestView digest(String scenario) {
        return switch (scenario) {
            case "full" -> digestFull();
            case "preview" -> digestPreview();
            case "small" -> digestSmall();
            case "first-day" -> digestFirstDay();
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

    private List<RepoCardView> fullDay() {
        return List.of(
                withDetailView(
                        full(
                                1,
                                "▲2",
                                RankTrend.UP,
                                MoleFace.HAPPY,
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
                withDetailView(
                        full(
                                2,
                                "▼1",
                                RankTrend.DOWN,
                                MoleFace.BASIC,
                                "+2,812",
                                "88.1k",
                                "5년 차",
                                "bigcorp/fast-db",
                                "백업이 2배 빨라진 데이터베이스",
                                "작은 서버에서도 가볍게 도는 데이터베이스예요.",
                                "공책 대신 서랍장에 정리하듯, 데이터를 빨리 찾게 나눠 담아요.",
                                "v2.1.0에서 백업 속도가 2배 빨라졌어요.",
                                "v2.1.0 릴리스 (11/24)",
                                null),
                        fastDbDetail()),
                full(
                        3,
                        "▲4",
                        RankTrend.UP,
                        MoleFace.BASIC,
                        "+1,234",
                        "5,678",
                        "생긴 지 6일",
                        "newbie/ai-review",
                        "생긴 지 6일 된 신인이 단숨에 3위로",
                        "터미널에서 AI에게 코드 리뷰를 맡기는 도구예요.",
                        "동료에게 리뷰를 부탁하듯, 명령 한 줄로 AI가 바뀐 코드를 읽고 의견을 줘요.",
                        null,
                        null,
                        "README에 따르면 사내에서 1년 동안 쓰던 도구를 공개했어요."),
                full(
                        4,
                        "▲3",
                        RankTrend.UP,
                        MoleFace.BASIC,
                        "+1,120",
                        "12.4k",
                        "2년 차",
                        "team/doc-gen",
                        "코드 주석이 문서 사이트로",
                        "코드 주석으로 문서 사이트를 만들어 주는 도구예요.",
                        "메모만 잘 적어 두면 설명서가 저절로 만들어져요.",
                        "새 버전에서 한국어 검색을 지원하기 시작했어요.",
                        "v3.0.0 릴리스 (11/23), CHANGELOG 업데이트",
                        "검색 색인을 미리 만들어 두어서 큰 문서도 빨리 찾아요."),
                full(
                        5,
                        "–",
                        RankTrend.SAME,
                        MoleFace.BASIC,
                        "+980",
                        "3,321",
                        "1년 차",
                        "solo/tiny-ui",
                        "파일 하나로 끝나는 UI 모음",
                        "버튼과 입력창을 한 줄로 만드는 UI 모음이에요.",
                        "레고 블록처럼 필요한 화면 조각을 골라 붙이면 돼요.",
                        "README에 새 예제 20개가 생겼어요.",
                        "README 업데이트",
                        "의존성이 없어서 파일 하나만 넣으면 돼요."),
                shortLine(6, "▲1", RankTrend.UP, MoleFace.BASIC, "+2,104", "88.1k", "6년 차", "classic/steady"),
                full(
                        7,
                        "▼4",
                        RankTrend.DOWN,
                        MoleFace.BASIC,
                        "+760",
                        "20.0k",
                        "3년 차",
                        "web/fast-router",
                        "주소만 바꿔도 화면이 바로 바뀌는 라우터",
                        "웹 화면 사이를 오가는 길을 정해 주는 도구예요.",
                        "지하철 노선도처럼 어느 주소에서 어느 화면으로 갈지 정해 둬요.",
                        "v5.0이 나오면서 설정 코드가 절반으로 줄었어요.",
                        "v5.0.0 릴리스 (11/22)",
                        "예전 설정도 그대로 읽어서 옮기기 쉬워요."),
                full(
                        8,
                        null,
                        null,
                        MoleFace.SURPRISED,
                        "+640",
                        "1,250",
                        "생긴 지 12일",
                        "maker/pixel-art",
                        "그림판처럼 쓰는 픽셀 아트 편집기",
                        "브라우저에서 바로 쓰는 픽셀 아트 편집기예요.",
                        "모눈종이에 한 칸씩 색을 칠하듯 그림을 그려요.",
                        "애니메이션 내보내기가 새로 생겼어요.",
                        "CHANGELOG 업데이트",
                        "만든 그림을 GIF로 바로 저장할 수 있어요."),
                full(
                        9,
                        "–",
                        RankTrend.SAME,
                        MoleFace.BASIC,
                        "+520",
                        "9,999",
                        "7개월 차",
                        "data/csv-kit",
                        "엑셀 없이 CSV를 다루는 명령어 모음",
                        "터미널에서 CSV 파일을 거르고 합치는 도구예요.",
                        "표 계산기를 열지 않고도 표를 자르고 붙일 수 있어요.",
                        "큰 파일을 나눠 읽게 되면서 메모리를 덜 써요.",
                        "README 업데이트",
                        "1GB 넘는 파일도 한 번에 처리해요."),
                full(
                        10,
                        "▼1",
                        RankTrend.DOWN,
                        MoleFace.BASIC,
                        "+410",
                        "1000.0k",
                        "9년 차",
                        "giant/framework",
                        "100만 스타 프레임워크의 새 버전",
                        "웹 서비스를 만드는 데 쓰는 프레임워크예요.",
                        "집을 지을 때 쓰는 뼈대처럼 기본 구조를 미리 갖춰 줘요.",
                        "v10.0에서 처음 뜨는 속도가 두 배가 됐어요.",
                        "v10.0.0 릴리스 (11/25)",
                        "오래된 API 몇 개가 빠져서 안내를 보고 옮겨야 해요."));
    }

    private List<RepoCardView> smallDay() {
        List<RepoCardView> full = fullDay();
        return List.of(
                full.get(0),
                full.get(1),
                shortLine(3, "▲4", RankTrend.UP, MoleFace.BASIC, "+1,234", "5,678", "생긴 지 6일", "newbie/ai-review"),
                shortLine(4, "▲3", RankTrend.UP, MoleFace.BASIC, "+1,120", "12.4k", "2년 차", "team/doc-gen"),
                full.get(4),
                shortLine(6, "▲1", RankTrend.UP, MoleFace.BASIC, "+2,104", "88.1k", "6년 차", "classic/steady"),
                shortLine(7, "▼4", RankTrend.DOWN, MoleFace.BASIC, "+760", "20.0k", "3년 차", "web/fast-router"),
                shortLine(8, null, null, MoleFace.SURPRISED, "+640", "1,250", "생긴 지 12일", "maker/pixel-art"),
                shortLine(9, "–", RankTrend.SAME, MoleFace.BASIC, "+520", "9,999", "7개월 차", "data/csv-kit"),
                shortLine(10, "▼1", RankTrend.DOWN, MoleFace.BASIC, "+410", "1000.0k", "9년 차", "giant/framework"));
    }

    private List<RepoCardView> firstDay() {
        List<RepoCardView> full = fullDay();
        List<RepoCardView> day = new ArrayList<>();
        day.add(withoutPreviousRank(full.getFirst(), MoleFace.HAPPY));
        full.stream().skip(1).map(c -> withoutPreviousRank(c, MoleFace.BASIC)).forEach(day::add);
        return List.copyOf(day);
    }

    private DigestView digest(boolean preview, List<RepoCardView> top10) {
        int total = top10.size();
        return new DigestView(
                DATE,
                "11월 25일 (수)",
                "11/25",
                preview,
                "[깃줍] 11/25 오늘 주운 레포 " + total + "개",
                top10.getFirst().hook(),
                total,
                top10,
                baseUrl + "/archive",
                baseUrl + "/archive/" + DATE);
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
                todayStars,
                totalStars,
                age,
                fullName,
                hook,
                oneLiner,
                easy,
                reason,
                evidence,
                detail);
    }

    private RepoCardView shortLine(
            int rank,
            @Nullable String rankChange,
            @Nullable RankTrend trend,
            MoleFace face,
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
                todayStars,
                totalStars,
                age,
                fullName,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    private RepoCardView card(
            CardKind kind,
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
                todayStars,
                totalStars,
                age,
                hook,
                oneLiner,
                easy,
                reason,
                evidence,
                detail,
                null);
    }

    private static @Nullable DetailView turboLintDetail() {
        return DetailViews.of(
                new DetailDoc(List.of(
                        new DetailDoc.Section(
                                "어떤 프로젝트인가요",
                                List.of(
                                        "**turbo-lint**는 코드를 저장할 때마다 실수를 찾아 주는 린터예요.",
                                        "설정 파일 없이 `turbo-lint .` 한 줄로 바로 검사해요."),
                                null),
                        new DetailDoc.Section(
                                "어떻게 쓰나요",
                                List.of("설치부터 결과 확인까지 네 단계예요. README의 <b>태그 글자</b>는 꾸밈 없이 글자 그대로 보여요."),
                                List.of(
                                        new DetailDoc.FlowStep("패키지 설치", "`npm i -D turbo-lint`로 설치해요"),
                                        new DetailDoc.FlowStep("규칙 파일 쓰기", "필요하면 `turbo.json`에 규칙을 적어요"),
                                        new DetailDoc.FlowStep("폴더 검사 실행", "`turbo-lint .`으로 폴더 전체를 검사해요"),
                                        new DetailDoc.FlowStep("자동 고치기", "**--fix**를 붙이면 고칠 수 있는 것은 바로 고쳐요"))),
                        new DetailDoc.Section(
                                "무엇이 들어 있나요", List.of("기본 규칙 **120개**와 편집기 확장, CI용 명령이 함께 들어 있어요."), null),
                        new DetailDoc.Section("최근에 바뀐 점", List.of("**v2.0**에서 검사 엔진을 새로 써서 검사 속도가 10배 빨라졌어요."), null),
                        new DetailDoc.Section(
                                "알아 둘 점", List.of("v1의 `.turborc` 설정 파일은 v2에서 읽지 않으니 `turbo.json`으로 옮겨야 해요."), null))),
                "acme--turbo-lint");
    }

    private static @Nullable DetailView fastDbDetail() {
        return DetailViews.of(
                new DetailDoc(List.of(
                        new DetailDoc.Section("어떤 프로젝트인가요", List.of("**fast-db**는 작은 서버에서도 가볍게 도는 데이터베이스예요."), null),
                        new DetailDoc.Section(
                                "최근에 바뀐 점",
                                List.of(
                                        "**v2.1.0**부터 백업을 여러 조각으로 나눠 동시에 써요.",
                                        "설정 파일 형식이 바뀌어서 `fast-db migrate-config`로 옮겨야 해요."),
                                null))),
                "bigcorp--fast-db");
    }
}
