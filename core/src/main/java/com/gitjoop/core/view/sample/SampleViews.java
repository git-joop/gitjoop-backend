package com.gitjoop.core.view.sample;

import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.IntroHistoryView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.OperatorAlertView;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SubscribeError;
import com.gitjoop.core.view.SubscribeForm;
import com.gitjoop.core.view.admin.AdminAnalysisInputView;
import com.gitjoop.core.view.admin.AdminConfirmView;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminRunRowView;
import com.gitjoop.core.view.admin.AdminSecretView;
import com.gitjoop.core.view.admin.AdminSettingsView;
import com.gitjoop.core.view.format.DisplayText;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class SampleViews {

    public static final LocalDate DATE = LocalDate.of(2026, 11, 25);

    private final String baseUrl;

    public SampleViews(String baseUrl) {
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

    public DigestView home(String scenario) {
        return switch (scenario) {
            case "latest" -> digestFull();
            case "none" -> null;
            default -> throw unknown("W1", scenario);
        };
    }

    private List<RepoCardView> fullDay() {
        return List.of(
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
                        "v2.0에서는 검사 엔진을 새로 썼어요.\n설정 파일 없이도 바로 쓸 수 있어요."),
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
                        "설정 파일 형식이 바뀌어서 올리기 전에 안내를 읽어야 해요."),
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

    private static RepoCardView withoutPreviousRank(RepoCardView c, MoleFace face) {
        return copy(c, null, null, face);
    }

    private static RepoCardView withFace(RepoCardView c, MoleFace face) {
        return copy(c, c.rankChange(), c.trend(), face);
    }

    private static RepoCardView copy(RepoCardView c, String rankChange, RankTrend trend, MoleFace face) {
        return new RepoCardView(
                c.kind(),
                c.fullName(),
                c.githubUrl(),
                c.anchorId(),
                c.detailUrl(),
                c.repoPageUrl(),
                c.rank(),
                c.rankLabel(),
                rankChange,
                trend,
                face,
                c.todayStars(),
                c.totalStars(),
                c.ageLabel(),
                c.hook(),
                c.oneLiner(),
                c.easyExplanation(),
                c.reason(),
                c.evidenceText(),
                c.detail());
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
            String rankChange,
            RankTrend trend,
            MoleFace face,
            String todayStars,
            String totalStars,
            String age,
            String fullName,
            String hook,
            String oneLiner,
            String easy,
            String reason,
            String evidence,
            String detail) {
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
            String rankChange,
            RankTrend trend,
            MoleFace face,
            String todayStars,
            String totalStars,
            String age,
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
            String rankChange,
            RankTrend trend,
            MoleFace face,
            String todayStars,
            String totalStars,
            String age,
            String fullName,
            String hook,
            String oneLiner,
            String easy,
            String reason,
            String evidence,
            String detail) {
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
                detail);
    }

    public ArchiveListView archiveList() {
        String[] weekdays = {"수", "화", "월", "일", "토"};
        String[] headlines = {
            "4년 차 린터가 하루 만에 1위로 올라섰어요",
            "오늘의 1위: bigcorp/fast-db",
            "브라우저를 조종하는 AI가 1위에",
            "주말에도 꾸준한 데이터베이스",
            "생긴 지 3일 된 신인의 질주"
        };
        List<ArchiveItemView> items = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            LocalDate date = DATE.minusDays(i);
            items.add(new ArchiveItemView(
                    date,
                    String.format(Locale.ROOT, "%d월 %d일 (%s)", date.getMonthValue(), date.getDayOfMonth(), weekdays[i]),
                    "/archive/" + date,
                    headlines[i],
                    10));
        }
        return new ArchiveListView(List.copyOf(items));
    }

    public ArchiveListView archiveEmpty() {
        return new ArchiveListView(List.of());
    }

    public ArchiveListView archive(String scenario) {
        return switch (scenario) {
            case "list" -> archiveList();
            case "empty" -> archiveEmpty();
            default -> throw unknown("archive", scenario);
        };
    }

    public RepoPageView repoWithIntro() {
        RepoCardView latest = withFace(digestFull().top10().getFirst(), MoleFace.BASIC);
        return new RepoPageView(
                latest.fullName(),
                latest.githubUrl(),
                "45.2k",
                "4년 차",
                latest,
                "11/25",
                List.of(
                        history(DATE, "1위", "전체 소개", latest.anchorId()),
                        history(DATE.minusDays(1), "3위", "짧은 소개", latest.anchorId()),
                        history(DATE.minusDays(5), "7위", "전체 소개", latest.anchorId())));
    }

    public RepoPageView repoNoIntro() {
        String fullName = "classic/steady";
        String anchorId = "classic--steady";
        return new RepoPageView(
                fullName,
                "https://github.com/" + fullName,
                "88.1k",
                "6년 차",
                null,
                null,
                List.of(history(DATE, "6위", "짧은 소개", anchorId), history(DATE.minusDays(1), "3위", "짧은 소개", anchorId)));
    }

    public RepoPageView repo(String scenario) {
        return switch (scenario) {
            case "with-intro" -> repoWithIntro();
            case "no-intro" -> repoNoIntro();
            default -> throw unknown("repo", scenario);
        };
    }

    private static IntroHistoryView history(LocalDate date, String rankLabel, String volumeLabel, String anchorId) {
        return new IntroHistoryView(
                date,
                date.getMonthValue() + "/" + date.getDayOfMonth(),
                rankLabel,
                volumeLabel,
                "/archive/" + date + "#" + anchorId);
    }

    public SubscribeForm form(String scenario) {
        return switch (scenario) {
            case "blank" -> SubscribeForm.blank();
            case "invalid-email" -> new SubscribeForm("not-an-email", true, formErrors(scenario));
            case "consent-required" -> new SubscribeForm("reader@example.com", false, formErrors(scenario));
            default -> throw unknown("form", scenario);
        };
    }

    public Set<SubscribeError> formErrors(String scenario) {
        return switch (scenario) {
            case "blank" -> EnumSet.noneOf(SubscribeError.class);
            case "invalid-email" -> EnumSet.of(SubscribeError.INVALID_EMAIL);
            case "consent-required" -> EnumSet.of(SubscribeError.CONSENT_REQUIRED);
            default -> throw unknown("form", scenario);
        };
    }

    public OperatorAlertView alert(AlertType type) {
        String message = switch (type) {
            case COLLECT_FAILED -> "Trending에서 레포 7개만 읽었어요(10개 미만). 오늘은 분석과 발송을 하지 않아요.";
            case COLLECT_MISSED -> "05:05까지 수집을 시작하지 못했어요. 오늘은 건너뛰어요.";
            case SEND_MISSED -> "08:05까지 발송을 시작하지 못했어요. 오늘 메일은 보내지 않아요.";
            case SEND_INTERRUPTED -> "발송 도중 서버가 멈췄어요. 구독자 120명 중 45명에게 보냈고, 남은 구독자에게는 보내지 않아요.";
            case AI_COST_LIMIT -> "오늘 AI 비용이 $5.02로 한도($5)를 넘었어요. 남은 레포 3개는 짧은 소개로 바꿨어요.";
            case ALL_SHORT -> "오늘 소개 10개가 모두 짧은 소개입니다. 메일은 그대로 보냅니다." + " Anthropic API 키·GitHub 토큰·AI 비용 한도를 확인해 주세요.";
            case STEP_FAILED ->
                "FETCHING_DETAIL 단계가 실패했습니다 (IllegalStateException)."
                        + " 상태를 그대로 두고 다음 tick에서 다시 시도합니다. 08:05까지 발송을 시작하지 못하면 발송 놓침 알림이 갑니다.";
            case DEPLOY_DONE -> "Resend: 정상 (메시지 ID 4ef9a417-02e9-4d39-ad75-9611e0fcc33c)\n디스코드: 정상";
            case RESEND_CHECK_FAILED ->
                "05:00 배치 시작 때 Resend 연결 확인이 실패했습니다: Resend 발송 요청이 실패했습니다: HTTP 403 validation_error"
                        + "\n\n수집·분석은 그대로 하고 08:00 발송도 그대로 시도합니다. RESEND_API_KEY와 보내는 도메인 인증을 확인해 주세요.";
            case DISCORD_CHECK_FAILED ->
                "05:00 배치 시작 때 디스코드 웹훅 확인이 실패했습니다: HTTP 404"
                        + "\n\n이 문제가 풀릴 때까지 운영자 알림이 디스코드로 오지 않습니다."
                        + " 웹훅이 지워졌으면 새 웹훅 주소를 DISCORD_WEBHOOK_URL에 넣고 운영 앱을 다시 띄워 주세요.";
        };
        return new OperatorAlertView(type, type.label(), DATE, message);
    }

    public OperatorAlertView alert(String scenario) {
        for (AlertType type : AlertType.values()) {
            if (scenarioName(type).equals(scenario)) {
                return alert(type);
            }
        }
        throw unknown("alert", scenario);
    }

    public static String scenarioName(AlertType type) {
        return type.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public record AdminScreen<T>(AdminHeaderView admin, AdminNotice notice, T model) {}

    public static final LocalDate ADMIN_TODAY = LocalDate.of(2026, 12, 3);

    public static AdminHeaderView adminHeader(RunEnvironment environment) {
        return new AdminHeaderView(environment, environment.label(), environment == RunEnvironment.PRODUCTION);
    }

    public AdminScreen<AdminRunListView> adminRuns(String scenario) {
        return switch (scenario) {
            case "list" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        null,
                        new AdminRunListView(adminRows(true), ADMIN_TODAY.toString()));
            case "list-production" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.PRODUCTION),
                        AdminNotice.BATCH_STARTED,
                        new AdminRunListView(adminRows(false), ADMIN_TODAY.toString()));
            case "empty" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.LOCAL),
                        null,
                        new AdminRunListView(List.of(), ADMIN_TODAY.toString()));
            default -> throw unknown("admin/runs", scenario);
        };
    }

    private List<AdminRunRowView> adminRows(boolean withRunning) {
        LocalDate d = ADMIN_TODAY;
        return List.of(
                withRunning
                        ? adminRow(
                                d,
                                "ANALYZING",
                                "AI 분석 중",
                                true,
                                "성공 (25개)",
                                4,
                                0,
                                null,
                                "$0.88",
                                "발송 전",
                                false,
                                List.of())
                        : adminRow(
                                d,
                                "SENT",
                                "발송 끝",
                                false,
                                "성공 (25개)",
                                10,
                                0,
                                null,
                                "$2.41",
                                "구독자 128통 보냄",
                                false,
                                List.of()),
                adminRow(
                        d.minusDays(1),
                        "SENT",
                        "발송 끝",
                        false,
                        "성공 (25개)",
                        7,
                        3,
                        "AI 실패 1 · 비용 한도 2",
                        "$1.23",
                        "구독자 12통 보냄 · 실패 1",
                        false,
                        List.of("AI_COST_LIMIT 07:12")),
                adminRow(
                        d.minusDays(2),
                        "SENT",
                        "발송 끝 (중단)",
                        false,
                        "성공 (25개)",
                        9,
                        1,
                        "상세 수집 실패 1",
                        "$2.05",
                        "중단 · 구독자 45통 보냄 · 남음 75",
                        false,
                        List.of()),
                adminRow(
                        d.minusDays(3),
                        "SENT",
                        "발송 끝",
                        false,
                        "성공 (24개)",
                        10,
                        0,
                        null,
                        "$2.30",
                        "미리보기 1통 보냄",
                        true,
                        List.of()),
                adminRow(
                        d.minusDays(4),
                        "SEND_MISSED",
                        "발송 놓침",
                        false,
                        "성공 (25개)",
                        6,
                        4,
                        "마감 4",
                        "$1.70",
                        "발송 전",
                        true,
                        List.of("STEP_FAILED:ANALYZING 06:12")),
                adminRow(
                        d.minusDays(5),
                        "COLLECT_FAILED",
                        "수집 실패",
                        false,
                        "실패: Trending에서 레포 7개만 읽었어요(10개 미만)",
                        0,
                        0,
                        null,
                        "$0.00",
                        "발송 전",
                        false,
                        List.of()),
                adminRow(
                        d.minusDays(6),
                        "MISSED",
                        "수집 놓침",
                        false,
                        "수집 전",
                        0,
                        0,
                        null,
                        "$0.00",
                        "발송 전",
                        false,
                        List.of()));
    }

    private static AdminRunRowView adminRow(
            LocalDate date,
            String status,
            String statusLabel,
            boolean running,
            String collect,
            int full,
            int shortCount,
            String reasons,
            String cost,
            String send,
            boolean preview,
            List<String> alerts) {
        return new AdminRunRowView(
                date,
                DisplayText.dateLabel(date),
                "/admin/runs/" + date,
                status,
                statusLabel,
                running,
                collect,
                full,
                shortCount,
                reasons,
                cost,
                send,
                preview,
                alerts);
    }

    public AdminScreen<AdminRunDetailView> adminRun(String scenario) {
        LocalDate date = ADMIN_TODAY.minusDays(1);
        return switch (scenario) {
            case "sent" -> {
                List<AdminRepoView> repos = new ArrayList<>();
                for (int rank = 1; rank <= 10; rank++) {
                    repos.add(adminRepo(
                            date,
                            rank,
                            "acme",
                            "repo-" + rank,
                            "전체 소개",
                            null,
                            null,
                            "DONE",
                            fullOutput(rank),
                            null,
                            "$0.2" + (rank % 10),
                            "12/2 06:4" + (rank % 10),
                            true));
                }
                AdminRunRowView summary = adminRow(
                        date, "SENT", "발송 끝", false, "성공 (25개)", 10, 0, null, "$2.45", "미리보기 1통 보냄", true, List.of());
                yield new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        AdminNotice.REANALYZED,
                        new AdminRunDetailView(summary, true, repos, "/admin/runs/" + date + "/mail", true, false));
            }
            case "failed" -> {
                List<AdminRepoView> repos = List.of(
                        adminRepo(
                                date,
                                1,
                                "acme",
                                "turbo-lint",
                                "전체 소개",
                                null,
                                null,
                                "DONE",
                                fullOutput(1),
                                null,
                                "$0.31",
                                "12/2 06:41",
                                true),
                        adminRepo(
                                date,
                                2,
                                "byte",
                                "dance-ui",
                                "짧은 소개",
                                "AI 실패",
                                "응답이 REFUSAL로 끝남",
                                "FAILED",
                                "{\"stop_reason\":\"refusal\"}",
                                "응답이 REFUSAL로 끝남",
                                "$0.12",
                                "12/2 06:42",
                                true),
                        adminRepo(
                                date,
                                3,
                                "cloud",
                                "kit",
                                "짧은 소개",
                                "AI 실패",
                                "호출 실패: Read timed out",
                                "FAILED",
                                null,
                                "호출 실패: Read timed out",
                                null,
                                null,
                                true),
                        adminRepo(
                                date,
                                4,
                                "data",
                                "flow",
                                "짧은 소개",
                                "상세 수집 실패",
                                "README를 찾을 수 없음 (404)",
                                "NOT_REQUIRED",
                                null,
                                null,
                                null,
                                null,
                                false),
                        adminRepo(
                                date,
                                5,
                                "edge",
                                "proxy",
                                "짧은 소개",
                                "비용 한도",
                                null,
                                "COST_LIMIT",
                                null,
                                null,
                                null,
                                null,
                                true),
                        adminRepo(
                                date,
                                6,
                                "fast",
                                "query",
                                "짧은 소개",
                                "마감",
                                null,
                                "DEADLINE_PASSED",
                                "{\"hook\":\"늦게 도착한 응답\"}",
                                null,
                                "$0.29",
                                "12/2 07:51",
                                true));
                AdminRunRowView summary = adminRow(
                        date,
                        "SENT",
                        "발송 끝",
                        false,
                        "성공 (25개)",
                        1,
                        5,
                        "상세 수집 실패 1 · AI 실패 2 · 마감 1 · 비용 한도 1",
                        "$0.72",
                        "구독자 12통 보냄 · 실패 1",
                        false,
                        List.of("AI_COST_LIMIT 07:12"));
                yield new AdminScreen<>(
                        adminHeader(RunEnvironment.PRODUCTION),
                        AdminNotice.REANALYZE_AI_FAILED,
                        new AdminRunDetailView(summary, true, repos, "/admin/runs/" + date + "/mail", true, false));
            }
            case "running" -> {
                List<AdminRepoView> repos = List.of(
                        adminRepo(
                                ADMIN_TODAY,
                                1,
                                "acme",
                                "turbo-lint",
                                "전체 소개",
                                null,
                                null,
                                "DONE",
                                fullOutput(1),
                                null,
                                "$0.31",
                                "12/3 06:41",
                                false),
                        adminRepo(
                                ADMIN_TODAY,
                                2,
                                "byte",
                                "dance-ui",
                                "전체 소개",
                                null,
                                null,
                                "PENDING",
                                null,
                                null,
                                null,
                                null,
                                false));
                AdminRunRowView summary = adminRow(
                        ADMIN_TODAY,
                        "ANALYZING",
                        "AI 분석 중",
                        true,
                        "성공 (25개)",
                        2,
                        0,
                        null,
                        "$0.31",
                        "발송 전",
                        false,
                        List.of());
                yield new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        AdminNotice.BATCH_STARTED,
                        new AdminRunDetailView(
                                summary, true, repos, "/admin/runs/" + ADMIN_TODAY + "/mail", false, false));
            }
            case "none" -> {
                AdminRunRowView summary =
                        adminRow(date, null, "기록 없음", false, "수집 전", 0, 0, null, "$0.00", "발송 전", false, List.of());
                yield new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        null,
                        new AdminRunDetailView(summary, false, List.of(), null, false, true));
            }
            default -> throw unknown("admin/run", scenario);
        };
    }

    private static String fullOutput(int rank) {
        return "{\n  \"hook\": \"" + rank + "위 레포의 한 줄 훅\",\n  \"one_liner\": \"무엇을 하는 레포인지 한 문장\",\n"
                + "  \"easy_explanation\": \"쉬운 설명이 여러 줄로 이어집니다. 아주 긴 줄도 화면에서 감싸져야 합니다.\",\n"
                + "  \"reason\": null,\n  \"evidence_ids\": [],\n  \"detail\": \"자세한 설명\"\n}";
    }

    private static AdminRepoView adminRepo(
            LocalDate date,
            int rank,
            String owner,
            String name,
            String volumeLabel,
            String reasonLabel,
            String reasonDetail,
            String analysisStatus,
            String rawOutput,
            String failureReason,
            String cost,
            String analyzedAt,
            boolean reanalyzable) {
        String fullName = owner + "/" + name;
        String repoUrl = "/admin/runs/" + date + "/repos/" + fullName;
        return new AdminRepoView(
                rank,
                rank + "위",
                fullName,
                "https://github.com/" + fullName,
                owner + "--" + name,
                volumeLabel,
                reasonLabel,
                reasonDetail,
                analysisStatus,
                rawOutput,
                failureReason,
                cost,
                analyzedAt,
                repoUrl + "/input",
                repoUrl + "/reanalyze",
                reanalyzable);
    }

    public AdminScreen<AdminAnalysisInputView> adminInput(String scenario) {
        LocalDate date = ADMIN_TODAY.minusDays(1);
        String back = "/admin/runs/" + date + "#";
        return switch (scenario) {
            case "default" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        null,
                        new AdminAnalysisInputView(
                                date,
                                DisplayText.dateLabel(date),
                                "acme/turbo-lint",
                                back + "acme--turbo-lint",
                                "너는 GitHub 레포를 한국어로 소개하는 편집자야.\n출력은 JSON 객체 하나로만 답해.",
                                "레포: acme/turbo-lint\n오늘 순위: 1위\n\n<readme>\n# turbo-lint\n빠른 린터\n</readme>"));
            case "none" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        null,
                        new AdminAnalysisInputView(
                                date, DisplayText.dateLabel(date), "data/flow", back + "data--flow", null, null));
            default -> throw unknown("admin/input", scenario);
        };
    }

    public AdminScreen<AdminSettingsView> adminSettings(String scenario) {
        return switch (scenario) {
            case "production" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.PRODUCTION),
                        null,
                        new AdminSettingsView(
                                "운영",
                                false,
                                "claude-opus-5-5",
                                "low",
                                "$5.00",
                                true,
                                true,
                                baseUrl,
                                "operator@example.com",
                                adminSecrets(true, true, true, true, false)));
            case "development" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        null,
                        new AdminSettingsView(
                                "개발",
                                true,
                                "claude-opus-5-5",
                                "low",
                                "$1.00",
                                false,
                                false,
                                "http://localhost:8081",
                                "operator@example.com",
                                adminSecrets(true, true, false, false, false)));
            default -> throw unknown("admin/settings", scenario);
        };
    }

    private static List<AdminSecretView> adminSecrets(
            boolean github, boolean anthropic, boolean resend, boolean webhook, boolean discord) {
        return List.of(
                new AdminSecretView("GITHUB_TOKEN", github),
                new AdminSecretView("ANTHROPIC_API_KEY", anthropic),
                new AdminSecretView("RESEND_API_KEY", resend),
                new AdminSecretView("RESEND_WEBHOOK_SECRET", webhook),
                new AdminSecretView("DISCORD_WEBHOOK_URL", discord));
    }

    public AdminScreen<AdminConfirmView> adminConfirm(String scenario) {
        LocalDate date = ADMIN_TODAY.minusDays(1);
        if (!scenario.equals("default")) {
            throw unknown("admin/confirm", scenario);
        }
        return new AdminScreen<>(
                adminHeader(RunEnvironment.PRODUCTION),
                null,
                new AdminConfirmView(
                        date, DisplayText.dateLabel(date), date.toString(), "/admin/batch", "/admin/runs/" + date));
    }

    private static IllegalArgumentException unknown(String target, String scenario) {
        return new UnknownScenarioException(target, scenario);
    }

    public static final class UnknownScenarioException extends IllegalArgumentException {
        public UnknownScenarioException(String target, String scenario) {
            super(target + "에 '" + scenario + "' 시나리오가 없습니다");
        }
    }
}
