package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.ADMIN_TODAY;
import static com.gitjoop.core.sample.SampleCommon.unknown;

import com.gitjoop.core.admin.AdminChart;
import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.describe.DailyAiCost;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.view.InquiryKind;
import com.gitjoop.core.view.OptionView;
import com.gitjoop.core.view.PageLinkView;
import com.gitjoop.core.view.PagerView;
import com.gitjoop.core.view.admin.AdminAnalysisInputView;
import com.gitjoop.core.view.admin.AdminConfirmView;
import com.gitjoop.core.view.admin.AdminCorrectionView;
import com.gitjoop.core.view.admin.AdminDayNumbersView;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminInquiryFilterView;
import com.gitjoop.core.view.admin.AdminInquiryListView;
import com.gitjoop.core.view.admin.AdminInquiryRowView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminOverviewView;
import com.gitjoop.core.view.admin.AdminRepoCallView;
import com.gitjoop.core.view.admin.AdminRepoDescriptionView;
import com.gitjoop.core.view.admin.AdminRepoListRowView;
import com.gitjoop.core.view.admin.AdminRepoListView;
import com.gitjoop.core.view.admin.AdminRepoPageView;
import com.gitjoop.core.view.admin.AdminRepoVersionView;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminRunRowView;
import com.gitjoop.core.view.admin.AdminSecretView;
import com.gitjoop.core.view.admin.AdminSettingsView;
import com.gitjoop.core.view.admin.AdminTileView;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class AdminSamples {

    private static final String FIRST_LABEL = "처음 들어온 저장소";
    private static final String STAYING_LABEL = "계속 있는 저장소";
    private static final String LINE_LABEL = "계속 있는 저장소 한 줄";
    private static final String STAYING_SKIP = "계속 있는 저장소라 AI를 부르지 않아요";
    private static final String MAIN_MODEL = "claude-opus-5-6";
    private static final String FALLBACK_MODEL = "claude-opus-4-8";
    private static final String REFUSED_CYBER = MAIN_MODEL + " 거절 · cyber · 보안 취약점을 악용하는 방법으로 읽힐 수 있어요";
    private static final String BOTH_REFUSED = MAIN_MODEL + " 거절(cyber) 뒤 " + FALLBACK_MODEL + ": 거절(분류 없음)";

    private static final String AI_SUMMARY = "코드를 빠르게 검사하는 린터예요.";
    private static final String UNCORRECTED = "지금은 두 칸 모두 AI 값이에요.";
    private static final String INQUIRIES = "/admin/inquiries";
    private static final String INQUIRY_LINES = "저장소 상세 화면에서 표가 넘쳐요.\n\n1. 휴대폰으로 열기\n2. 아래로 내리기";
    private static final String INQUIRY_HTML = "<b>굵은 글씨</b>도 보이면 좋겠어요. <script>alert('문의')</script> & 끝";

    private final String baseUrl;

    public AdminSamples(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public record AdminScreen<T>(
            AdminHeaderView admin, @Nullable AdminNotice notice, T model) {}

    public static AdminHeaderView adminHeader(RunEnvironment environment) {
        return adminHeader(environment, null);
    }

    private static AdminHeaderView adminHeader(RunEnvironment environment, @Nullable String uncheckedInquiries) {
        return new AdminHeaderView(
                environment, environment.label(), environment == RunEnvironment.PRODUCTION, uncheckedInquiries);
    }

    private static final String NO_RECORD = "기록 없음";
    private static final int OVERVIEW_DAYS = 30;
    private static final int OVERVIEW_TABLE_DAYS = 7;
    private static final int OVERVIEW_COST_DAYS = 24;
    private static final int OVERVIEW_NUMBER_DAYS = 5;

    public AdminScreen<AdminOverviewView> adminOverview(String scenario) {
        List<LocalDate> dates = ADMIN_TODAY
                .minusDays(OVERVIEW_DAYS - 1)
                .datesUntil(ADMIN_TODAY.plusDays(1))
                .toList();
        return switch (scenario) {
            case "default" ->
                new AdminScreen<>(adminHeader(RunEnvironment.PRODUCTION, "2"), null, recordedOverview(dates));
            case "empty" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.LOCAL),
                        null,
                        overview(
                                dates,
                                List.of(
                                        new AdminTileView("오늘 메일", NO_RECORD, null),
                                        new AdminTileView("활성 구독자", "0명", "최근 7일 기록 없음"),
                                        new AdminTileView("AI 비용 (30일)", NO_RECORD, "오늘 기록 없음 / 한도 $5.00"),
                                        new AdminTileView("발송 실패 (30일)", NO_RECORD, "수집 실패·놓침 없음"),
                                        new AdminTileView("결과 없는 검색 (7일)", NO_RECORD, "검색어는 저장하지 않아요")),
                                Map.of(),
                                Map.of()));
            default -> throw unknown("admin/overview", scenario);
        };
    }

    private static AdminOverviewView recordedOverview(List<LocalDate> dates) {
        Map<LocalDate, DailyAiCost> costs = new HashMap<>();
        for (int ago = 0; ago < OVERVIEW_COST_DAYS; ago++) {
            boolean nothingSpent = ago == 3 || ago == 5 || ago == 6;
            costs.put(
                    ADMIN_TODAY.minusDays(ago),
                    nothingSpent
                            ? DailyAiCost.ZERO
                            : new DailyAiCost(
                                    BigDecimal.valueOf(668L + 137L * (ago % 5), 3),
                                    BigDecimal.valueOf(ago == 7 ? 2221L : 90L * (ago % 4), 3)));
        }
        Map<LocalDate, Integer> subscribers = new HashMap<>();
        for (int ago = 0; ago < OVERVIEW_NUMBER_DAYS; ago++) {
            subscribers.put(ADMIN_TODAY.minusDays(ago), 128 - 3 * ago);
        }
        BigDecimal spent = costs.values().stream().map(DailyAiCost::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal spentToday =
                costs.getOrDefault(ADMIN_TODAY, DailyAiCost.ZERO).total();
        return overview(
                dates,
                List.of(
                        new AdminTileView("오늘 메일", "보냄", "08:00 · 128통"),
                        new AdminTileView("활성 구독자", "128명", "최근 7일 새 구독 20 · 해지 5"),
                        new AdminTileView("AI 비용 (30일)", usd(spent), "오늘 " + usd(spentToday) + " / 한도 $5.00"),
                        new AdminTileView("발송 실패 (30일)", "5통", "수집 실패·놓침 2일 (11/28, 11/27)"),
                        new AdminTileView("결과 없는 검색 (7일)", NO_RECORD, "검색어는 저장하지 않아요")),
                costs,
                subscribers);
    }

    private static AdminOverviewView overview(
            List<LocalDate> dates,
            List<AdminTileView> tiles,
            Map<LocalDate, DailyAiCost> costs,
            Map<LocalDate, Integer> subscribers) {
        List<AdminDayNumbersView> days = new ArrayList<>();
        for (int ago = 0; ago < OVERVIEW_TABLE_DAYS; ago++) {
            LocalDate date = ADMIN_TODAY.minusDays(ago);
            DailyAiCost cost = costs.get(date);
            Integer active = subscribers.get(date);
            days.add(new AdminDayNumbersView(
                    DisplayText.dateLabel(date),
                    active == null ? NO_RECORD : active.toString(),
                    active == null ? NO_RECORD : "4",
                    active == null ? NO_RECORD : "1",
                    active == null ? NO_RECORD : "1",
                    NO_RECORD,
                    cost == null ? NO_RECORD : usd(cost.intro()),
                    cost == null ? NO_RECORD : usd(cost.describe()),
                    cost == null ? NO_RECORD : usd(cost.total())));
        }
        return new AdminOverviewView(
                tiles, AdminChart.costs(dates, costs), AdminChart.subscribers(dates, subscribers), List.copyOf(days));
    }

    private static String usd(BigDecimal value) {
        return "$" + value.setScale(2, RoundingMode.HALF_UP).toPlainString();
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
                                counts(3, 1, 0, 6),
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
                                counts(3, 1, 0, 6),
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
                        counts(2, 1, 3, 4),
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
                        counts(5, 0, 1, 4),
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
                        counts(0, 0, 0, 10),
                        null,
                        "$0.00",
                        "미리보기 1통 보냄",
                        true,
                        List.of()),
                adminRow(
                        d.minusDays(4),
                        "SEND_MISSED",
                        "발송 놓침",
                        false,
                        "성공 (25개)",
                        counts(4, 1, 4, 1),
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
                        "실패: Trending에서 저장소 7개만 읽었어요(10개 미만)",
                        counts(0, 0, 0, 0),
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
                        counts(0, 0, 0, 0),
                        null,
                        "$0.00",
                        "발송 전",
                        false,
                        List.of()));
    }

    private record Counts(int full, int returnCount, int shortCount, int stay) {
        int newCount() {
            return full + returnCount + shortCount;
        }
    }

    private static Counts counts(int full, int returnCount, int shortCount, int stay) {
        return new Counts(full, returnCount, shortCount, stay);
    }

    private static AdminRunRowView adminRow(
            LocalDate date,
            @Nullable String status,
            String statusLabel,
            boolean running,
            String collect,
            Counts counts,
            @Nullable String reasons,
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
                counts.newCount(),
                counts.full(),
                counts.returnCount(),
                counts.shortCount(),
                counts.stay(),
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
                        date,
                        "SENT",
                        "발송 끝",
                        false,
                        "성공 (25개)",
                        counts(10, 0, 0, 0),
                        null,
                        "$2.45",
                        "미리보기 1통 보냄",
                        true,
                        List.of());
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
                                FALLBACK_MODEL,
                                REFUSED_CYBER,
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
                                BOTH_REFUSED,
                                "FAILED",
                                "{\"stop_reason\":\"refusal\"}",
                                BOTH_REFUSED,
                                FALLBACK_MODEL,
                                MAIN_MODEL + " 거절 · cyber",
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
                                true),
                        adminRepo(
                                date,
                                7,
                                "gram",
                                "parser",
                                "다시 돌아온 저장소",
                                "다시 돌아온 소개",
                                "마지막 소개일 이후 변화가 없어 AI를 부르지 않았어요",
                                null,
                                null,
                                "NO_CHANGE",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                false),
                        stayingRepo(date, 8, "hash", "map"),
                        stayingRepo(date, 9, "icon", "set"),
                        stayingRepo(date, 10, "json", "kit"));
                AdminRunRowView summary = adminRow(
                        date,
                        "SENT",
                        "발송 끝",
                        false,
                        "성공 (25개)",
                        counts(1, 1, 5, 3),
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
                        counts(2, 0, 0, 0),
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
                AdminRunRowView summary = adminRow(
                        date,
                        null,
                        "기록 없음",
                        false,
                        "수집 전",
                        counts(0, 0, 0, 0),
                        null,
                        "$0.00",
                        "발송 전",
                        false,
                        List.of());
                yield new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        null,
                        new AdminRunDetailView(summary, false, List.of(), null, false, true));
            }
            default -> throw unknown("admin/run", scenario);
        };
    }

    private static AdminRepoView stayingRepo(LocalDate date, int rank, String owner, String name) {
        return adminRepo(
                date,
                rank,
                owner,
                name,
                STAYING_LABEL,
                LINE_LABEL,
                STAYING_SKIP,
                null,
                null,
                "NOT_REQUIRED",
                null,
                null,
                null,
                null,
                null,
                null,
                false);
    }

    private static String fullOutput(int rank) {
        return "{\n  \"hook\": \"" + rank + "위 저장소의 한 줄 훅\",\n  \"one_liner\": \"무엇을 하는 저장소인지 한 문장\",\n"
                + "  \"easy_explanation\": \"쉬운 설명이 여러 줄로 이어집니다. 아주 긴 줄도 화면에서 감싸져야 합니다.\",\n"
                + "  \"reason\": null,\n  \"evidence_ids\": [],\n"
                + "  \"detail\": {\n"
                + "    \"overview\": {\"paragraphs\": [\"**한 줄 훅**이 붙은 저장소의 첫 소제목 문단\"], \"flow\": null},\n"
                + "    \"sections\": [{\"title\": \"어떻게 쓰나요\", \"paragraphs\": [\"`make run`으로 실행해요\"], "
                + "\"flow\": null}],\n"
                + "    \"recentChanges\": null,\n    \"notes\": null\n  }\n}";
    }

    private static AdminRepoView adminRepo(
            LocalDate date,
            int rank,
            String owner,
            String name,
            String volumeLabel,
            @Nullable String reasonLabel,
            @Nullable String reasonDetail,
            String analysisStatus,
            @Nullable String rawOutput,
            @Nullable String failureReason,
            @Nullable String cost,
            @Nullable String analyzedAt,
            boolean reanalyzable) {
        return adminRepo(
                date,
                rank,
                owner,
                name,
                volumeLabel,
                reasonLabel,
                reasonDetail,
                analysisStatus,
                rawOutput,
                failureReason,
                rawOutput == null ? null : MAIN_MODEL,
                null,
                cost,
                analyzedAt,
                reanalyzable);
    }

    private static AdminRepoView adminRepo(
            LocalDate date,
            int rank,
            String owner,
            String name,
            String volumeLabel,
            @Nullable String reasonLabel,
            @Nullable String reasonDetail,
            String analysisStatus,
            @Nullable String rawOutput,
            @Nullable String failureReason,
            @Nullable String aiModel,
            @Nullable String refusal,
            @Nullable String cost,
            @Nullable String analyzedAt,
            boolean reanalyzable) {
        return adminRepo(
                date,
                rank,
                owner,
                name,
                FIRST_LABEL,
                volumeLabel,
                null,
                reasonLabel,
                reasonDetail,
                analysisStatus,
                rawOutput,
                failureReason,
                aiModel,
                refusal,
                cost,
                analyzedAt,
                reanalyzable);
    }

    private static AdminRepoView adminRepo(
            LocalDate date,
            int rank,
            String owner,
            String name,
            String kindLabel,
            String volumeLabel,
            @Nullable String skipLabel,
            @Nullable String reasonLabel,
            @Nullable String reasonDetail,
            String analysisStatus,
            @Nullable String rawOutput,
            @Nullable String failureReason,
            @Nullable String aiModel,
            @Nullable String refusal,
            @Nullable String cost,
            @Nullable String analyzedAt,
            boolean reanalyzable) {
        String fullName = owner + "/" + name;
        String repoUrl = "/admin/runs/" + date + "/repos/" + fullName;
        return new AdminRepoView(
                rank,
                rank + "위",
                fullName,
                "https://github.com/" + fullName,
                owner + "--" + name,
                kindLabel,
                volumeLabel,
                skipLabel,
                reasonLabel,
                reasonDetail,
                analysisStatus,
                rawOutput,
                failureReason,
                aiModel,
                refusal,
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
                                "너는 GitHub 저장소를 한국어로 소개하는 편집자야.\n출력은 JSON 객체 하나로만 답해.",
                                "저장소: acme/turbo-lint\n오늘 순위: 1위\n\n<readme>\n# turbo-lint\n빠른 린터\n</readme>"));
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
                                MAIN_MODEL,
                                "high",
                                FALLBACK_MODEL,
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
                                MAIN_MODEL,
                                "high",
                                FALLBACK_MODEL,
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

    public AdminScreen<AdminRepoListView> adminRepos(String scenario) {
        return switch (scenario) {
            case "list" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        AdminNotice.REPO_INFO_STARTED,
                        new AdminRepoListView(
                                List.of(
                                        repoRow("acme/turbo-lint", 0, "있음 12/2", "있음", 0, 0),
                                        repoRow("byte/dance-ui", 0, "있음 11/28 · 마지막 시도 실패", "숨김", 0, 0),
                                        repoRow("cloud/kit", 1, "한도로 미룸 12/2", "없음", 0, 0),
                                        repoRow("data/flow", 3, "실패 11/30", "있음", 1, 3),
                                        repoRow("edge/proxy", 5, "없음", "없음", null, 0)),
                                null,
                                "$0.42"));
            case "search" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.PRODUCTION),
                        AdminNotice.DESCRIBE_DISABLED,
                        new AdminRepoListView(
                                List.of(repoRow("acme/turbo-lint", 0, "있음 12/2", "있음", 0, 0)), "turbo", "$0.00"));
            case "empty" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.LOCAL), null, new AdminRepoListView(List.of(), "없는-이름", "$0.00"));
            default -> throw unknown("admin/repos", scenario);
        };
    }

    private static AdminRepoListRowView repoRow(
            String fullName,
            int introDaysAgo,
            String descriptionLabel,
            String imageLabel,
            @Nullable Integer infoDaysAgo,
            int failStreak) {
        LocalDate lastIntro = ADMIN_TODAY.minusDays(introDaysAgo);
        return new AdminRepoListRowView(
                fullName,
                "/admin/repos/" + fullName,
                lastIntro,
                DisplayText.shortDateLabel(lastIntro),
                descriptionLabel,
                imageLabel,
                infoDaysAgo == null ? null : DisplayText.shortDateLabel(ADMIN_TODAY.minusDays(infoDaysAgo)),
                failStreak > 0 ? failStreak + "일째 못 받음" : null);
    }

    public AdminScreen<AdminInquiryListView> adminInquiries(String scenario) {
        return switch (scenario) {
            case "list" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.PRODUCTION, "2"),
                        AdminNotice.INQUIRY_CHECKED,
                        new AdminInquiryListView(
                                inquiryFilters(""),
                                List.of(
                                        inquiryRow(4, "12/3 09:12", InquiryKind.BUG, INQUIRY_LINES, false),
                                        inquiryRow(3, "12/2 21:40", InquiryKind.OPINION, INQUIRY_HTML, true),
                                        inquiryRow(2, "12/1 08:05", InquiryKind.OTHER, "매일 잘 보고 있어요.", false),
                                        inquiryRow(1, "11/30 13:27", InquiryKind.BUG, "링크가 열리지 않아요.", true)),
                                "",
                                2,
                                new PagerView(
                                        INQUIRIES,
                                        null,
                                        List.of(
                                                new PageLinkView("1", INQUIRIES, false),
                                                new PageLinkView("2", INQUIRIES + "?page=2", true)))));
            case "filtered" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT, "2"),
                        AdminNotice.INQUIRY_UNCHECKED,
                        new AdminInquiryListView(
                                inquiryFilters("unchecked"),
                                List.of(
                                        inquiryRow(4, "12/3 09:12", InquiryKind.BUG, INQUIRY_LINES, false),
                                        inquiryRow(2, "12/1 08:05", InquiryKind.OTHER, "매일 잘 보고 있어요.", false)),
                                "unchecked",
                                1,
                                null));
            case "empty" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.LOCAL),
                        null,
                        new AdminInquiryListView(inquiryFilters(""), List.of(), "", 1, null));
            default -> throw unknown("admin/inquiries", scenario);
        };
    }

    private static List<AdminInquiryFilterView> inquiryFilters(String current) {
        List<AdminInquiryFilterView> filters = new ArrayList<>();
        filters.add(new AdminInquiryFilterView("전체", INQUIRIES, current.isEmpty()));
        filters.add(inquiryFilter("확인 안 함", "unchecked", current));
        for (InquiryKind kind : InquiryKind.values()) {
            filters.add(inquiryFilter(kind.label(), kind.value(), current));
        }
        return filters;
    }

    private static AdminInquiryFilterView inquiryFilter(String label, String value, String current) {
        return new AdminInquiryFilterView(label, INQUIRIES + "?filter=" + value, value.equals(current));
    }

    private static AdminInquiryRowView inquiryRow(
            long id, String receivedAtLabel, InquiryKind kind, String content, boolean checked) {
        return new AdminInquiryRowView(
                id,
                "inquiry-" + id,
                receivedAtLabel,
                kind.label(),
                content,
                checked,
                checked ? "확인함" : "확인 안 함",
                INQUIRIES + "/" + id + "/checked");
    }

    public AdminScreen<AdminRepoPageView> adminRepo(String scenario) {
        return switch (scenario) {
            case "described" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        AdminNotice.DESCRIPTION_REMADE,
                        repoPage(
                                "acme/turbo-lint",
                                "있음",
                                false,
                                correction(
                                        "acme/turbo-lint",
                                        DescriptionCategory.DEV_TOOLS,
                                        AI_SUMMARY,
                                        UNCORRECTED,
                                        false,
                                        null),
                                repoDescription(),
                                List.of(
                                        new AdminRepoVersionView("12/2", "관리자 다시 만들기", "설치 방법이 추가됐어요", true),
                                        new AdminRepoVersionView("11/20", "고쳐 쓰기", "플러그인 기능이 추가됐어요", false),
                                        new AdminRepoVersionView("11/3", "새로 만들기", null, false)),
                                List.of(
                                        new AdminRepoCallView(
                                                "12/2",
                                                "관리자 다시 만들기",
                                                "성공",
                                                MAIN_MODEL,
                                                null,
                                                "$0.08",
                                                null,
                                                null,
                                                "{\n  \"summary\": \"코드를 빠르게 검사하는 린터예요.\"\n}"),
                                        new AdminRepoCallView(
                                                "11/28",
                                                "고쳐 쓸지 판단",
                                                "성공",
                                                MAIN_MODEL,
                                                "영향 없음: 배지와 버전 숫자만 바뀌었어요",
                                                "$0.01",
                                                null,
                                                null,
                                                "{\"affects\": false}"),
                                        new AdminRepoCallView(
                                                "11/25",
                                                "고쳐 쓰기",
                                                "실패",
                                                null,
                                                null,
                                                null,
                                                "호출 실패: Read timed out",
                                                null,
                                                null),
                                        new AdminRepoCallView(
                                                "11/24", "고쳐 쓰기", "한도로 미룸", null, null, null, null, null, null))));
            case "hidden" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.PRODUCTION),
                        AdminNotice.IMAGE_HIDDEN,
                        repoPage(
                                "byte/dance-ui",
                                "숨김",
                                true,
                                correction(
                                        "byte/dance-ui",
                                        DescriptionCategory.DEV_TOOLS,
                                        AI_SUMMARY,
                                        UNCORRECTED,
                                        false,
                                        null),
                                repoDescription(),
                                List.of(new AdminRepoVersionView("11/28", "새로 만들기", null, true)),
                                List.of(
                                        new AdminRepoCallView(
                                                "11/28",
                                                "새로 만들기",
                                                "성공",
                                                FALLBACK_MODEL + " (거절 뒤 다시 요청)",
                                                null,
                                                "$0.07",
                                                null,
                                                null,
                                                "{\"summary\": \"UI 조각 모음\"}"),
                                        new AdminRepoCallView(
                                                "11/28",
                                                "새로 만들기",
                                                "실패",
                                                MAIN_MODEL,
                                                null,
                                                "$0.00",
                                                MAIN_MODEL + " 거절(cyber)",
                                                REFUSED_CYBER,
                                                null))));
            case "none" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        AdminNotice.DESCRIPTION_AI_FAILED,
                        repoPage(
                                "edge/proxy",
                                "없음",
                                false,
                                null,
                                null,
                                List.of(),
                                List.of(new AdminRepoCallView(
                                        "12/2",
                                        "새로 만들기",
                                        "실패",
                                        MAIN_MODEL,
                                        null,
                                        "$0.03",
                                        "응답을 읽을 수 없음: JSON이 아님 (Unexpected character)",
                                        null,
                                        "죄송하지만 JSON으로 답할 수 없어요."))));
            case "corrected" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.DEVELOPMENT),
                        AdminNotice.CORRECTION_SAVED,
                        correctedPage(correction(
                                "acme/turbo-lint",
                                DescriptionCategory.DEV_TOOLS,
                                "코드의 실수를 저장하기 전에 찾아 주는 <b>검사 도구</b>예요.",
                                "운영자가 고친 값: 한 문장 설명(12/3)",
                                true,
                                null)));
            case "correction-error" ->
                new AdminScreen<>(
                        adminHeader(RunEnvironment.PRODUCTION),
                        null,
                        correctedPage(correction(
                                "acme/turbo-lint",
                                DescriptionCategory.AUTOMATION,
                                "가".repeat(201),
                                UNCORRECTED,
                                false,
                                "한 문장 설명은 200자까지 적을 수 있어요.")));
            default -> throw unknown("admin/repo", scenario);
        };
    }

    private static AdminRepoPageView correctedPage(AdminCorrectionView correction) {
        return repoPage(
                "acme/turbo-lint",
                "있음",
                false,
                correction,
                repoDescription(),
                List.of(new AdminRepoVersionView("12/2", "관리자 다시 만들기", "설치 방법이 추가됐어요", true)),
                List.of());
    }

    private static AdminCorrectionView correction(
            String fullName,
            DescriptionCategory category,
            String summary,
            String statusLabel,
            boolean corrected,
            @Nullable String summaryError) {
        String base = "/admin/repos/" + fullName + "/correction";
        return new AdminCorrectionView(
                base,
                base + "/reset",
                Arrays.stream(DescriptionCategory.values())
                        .map(c -> new OptionView(c.name(), DisplayText.categoryLabel(c), c == category))
                        .toList(),
                summary,
                DisplayText.categoryLabel(DescriptionCategory.DEV_TOOLS),
                AI_SUMMARY,
                statusLabel,
                corrected,
                summaryError);
    }

    private static AdminRepoPageView repoPage(
            String fullName,
            String imageLabel,
            boolean hidden,
            @Nullable AdminCorrectionView correction,
            @Nullable AdminRepoDescriptionView description,
            List<AdminRepoVersionView> versions,
            List<AdminRepoCallView> calls) {
        String base = "/admin/repos/" + fullName;
        boolean hasImage = !imageLabel.equals("없음");
        return new AdminRepoPageView(
                fullName,
                "https://github.com/" + fullName,
                "/repos/" + fullName,
                base + "/description",
                imageLabel,
                hasImage,
                hidden,
                hasImage ? base + "/image" : null,
                base + "/image",
                correction,
                description,
                versions,
                calls);
    }

    private static AdminRepoDescriptionView repoDescription() {
        return new AdminRepoDescriptionView(
                "12/2",
                "관리자 다시 만들기",
                "개발 도구",
                AI_SUMMARY,
                List.of("여러 언어 검사", "자동 고침", "플러그인"),
                List.of("코드에서 실수를 찾아 알려 주는 도구예요. **Rust**로 만들어 빨라요."),
                List.of("파일을 읽어 규칙마다 검사하고, 고칠 수 있는 것은 `--fix`로 바로 고쳐요."),
                List.of("읽기 — 파일을 읽어요", "검사 — 규칙을 적용해요", "고치기 — 결과를 써요"),
                List.of("큰 코드베이스를 빠르게 검사하고 싶은 개발자에게 맞아요."),
                "설치 방법이 추가됐어요");
    }
}
