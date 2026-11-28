package com.gitjoop.core.view.sample;

import com.gitjoop.core.view.AlertType;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.BadgeView;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.IntroHistoryView;
import com.gitjoop.core.view.OperatorAlertView;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SubscribeError;
import com.gitjoop.core.view.SubscribeForm;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 프론트엔드용 가짜 데이터 (05-tickets.md §3.1). 실제 조립(BE-006)과 상관없이 손으로 채운 값이다.
 *
 * <p>시나리오 이름: digest {@code full}·{@code preview}·{@code small}, W1 {@code latest}·{@code none},
 * archive {@code list}·{@code empty}, repo {@code with-intro}·{@code no-intro},
 * form {@code blank}·{@code invalid-email}·{@code consent-required}, alert는 {@link AlertType}마다 1개.
 */
public final class SampleViews {

    public static final LocalDate DATE = LocalDate.of(2026, 11, 25);

    private static final BadgeView TOP10 = new BadgeView("TOP10", "탑10");
    private static final BadgeView NEW = new BadgeView("NEW", "신규");
    private static final BadgeView REENTRY = new BadgeView("REENTRY", "재등장");

    private final String baseUrl;

    /** @param baseUrl 링크에 쓸 공개 기준 주소 (끝 "/" 없음) */
    public SampleViews(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    // ── digest ────────────────────────────────────────────────

    /** 4개 섹션과 카드 4종이 모두 있는 날. */
    public DigestView digestFull() {
        return digest(false, true);
    }

    /** {@link #digestFull()}과 같고 preview = true. */
    public DigestView digestPreview() {
        return digest(true, true);
    }

    /** ③·④가 빈 날. */
    public DigestView digestSmall() {
        return digest(false, false);
    }

    public DigestView digest(String scenario) {
        return switch (scenario) {
            case "full" -> digestFull();
            case "preview" -> digestPreview();
            case "small" -> digestSmall();
            default -> throw unknown("digest", scenario);
        };
    }

    /** W1 첫 화면의 digest: {@code latest}면 full, {@code none}이면 null. */
    public DigestView home(String scenario) {
        return switch (scenario) {
            case "latest" -> digestFull();
            case "none" -> null;
            default -> throw unknown("W1", scenario);
        };
    }

    private DigestView digest(boolean preview, boolean allSections) {
        List<RepoCardView> top10 = List.of(
                full(1, "▲2", RankTrend.UP, List.of(TOP10), "+3,412", "45.2k", "4년 차", "3일 연속 탑10",
                        "acme/turbo-lint",
                        "4년 차 린터가 하루 만에 1위로 올라섰어요",
                        "코드를 저장할 때마다 실수를 알려 주는 도구예요.",
                        "글을 쓰면 맞춤법 검사기가 빨간 줄을 그어 주듯, 코드에도 줄을 그어 줘요.",
                        "어제 v2.0이 나오면서 검사 속도가 10배 빨라졌어요.",
                        "v2.0.0 릴리스 (11/24), README 업데이트",
                        "v2.0에서는 검사 엔진을 새로 썼어요.\n설정 파일 없이도 바로 쓸 수 있어요."),
                change(2, "▲1", RankTrend.UP, "+812", "45.2k", "4년 차", "5일 연속 탑10",
                        "bigcorp/fast-db", "새 릴리스 v2.1.0",
                        "이번 릴리스에서는 백업이 2배 빨라지고, 설정 파일 형식이 바뀌었어요."),
                full(3, "첫 등장", RankTrend.NEW, List.of(TOP10, NEW), "+1,234", "5,678", "생긴 지 6일", "오늘 처음 탑10",
                        "newbie/ai-review",
                        "생긴 지 6일 된 신인이 단숨에 3위로",
                        "터미널에서 AI에게 코드 리뷰를 맡기는 도구예요.",
                        "동료에게 리뷰를 부탁하듯, 명령 한 줄로 AI가 바뀐 코드를 읽고 의견을 줘요.",
                        null, null,
                        "README에 따르면 사내에서 1년 동안 쓰던 도구를 공개했어요."),
                shortLine(6, "다시 등장", RankTrend.REENTRY, List.of(TOP10, REENTRY), "+2,020", "12.4k", "2년 차", "오늘 처음 탑10",
                        "old/comeback"));
        List<RepoCardView> newRepos = allSections ? List.of(
                full(14, "첫 등장", RankTrend.NEW, List.of(NEW), "+640", "1,250", "생긴 지 2일", null,
                        "solo/tiny-ui",
                        "이틀 만에 스타 1,250개를 모은 작은 UI 도구",
                        "버튼과 입력창을 한 줄로 만드는 UI 모음이에요.",
                        "레고 블록처럼 필요한 화면 조각을 골라 붙이면 돼요.",
                        null, null,
                        "의존성이 없어서 파일 하나만 넣으면 돼요."),
                full(18, "다시 등장", RankTrend.REENTRY, List.of(REENTRY), "+415", "8,900", "3년 차", null,
                        "team/back-again",
                        "석 달 만에 다시 돌아온 문서 생성기",
                        "코드 주석으로 문서 사이트를 만들어 주는 도구예요.",
                        "메모만 잘 적어 두면 설명서가 저절로 만들어져요.",
                        "새 버전에서 한국어 검색을 지원하기 시작했어요.",
                        "v3.0.0 릴리스 (11/23), CHANGELOG 추가",
                        "지난번에는 8월에 일주일 동안 Trending에 있었고, 그때 최고 순위는 12위였어요."))
                : List.of();
        List<RepoCardView> unanalyzed = allSections ? List.of(
                unanalyzed(27, List.of(NEW), "+430", "1,250", "someone/repo-x"),
                unanalyzed(34, List.of(REENTRY), "+215", "12.4k", "someone/repo-y"))
                : List.of();
        List<RepoCardView> staying = allSections ? List.of(
                shortLine(4, "▼1", RankTrend.DOWN, List.of(TOP10), "+2,104", "88.1k", "6년 차", "3일 연속 탑10",
                        "classic/steady"),
                shortLine(9, "–", RankTrend.SAME, List.of(TOP10), "+410", "3,321", "1년 차", "2일 연속 탑10",
                        "classic/same-place"))
                : List.of();

        int top10Count = top10.size();
        int newCount = newRepos.size() + unanalyzed.size();
        int stayingCount = staying.size();
        int total = top10Count + newCount + stayingCount;
        return new DigestView(
                DATE, "11월 25일 (수)", "11/25", preview,
                "[깃줍] 11/25 오늘 주운 레포 " + total + "개",
                top10.getFirst().hook(),
                total, top10Count, newCount, stayingCount,
                countSummary(top10Count, newCount, stayingCount),
                top10, newRepos, unanalyzed, staying,
                baseUrl + "/archive",
                baseUrl + "/archive/" + DATE);
    }

    private static String countSummary(int top10, int news, int staying) {
        StringBuilder sb = new StringBuilder();
        append(sb, "탑10", top10);
        append(sb, "새로 등장", news);
        append(sb, "계속 머무는", staying);
        return sb.toString();
    }

    private static void append(StringBuilder sb, String label, int count) {
        if (count == 0) {
            return;
        }
        if (!sb.isEmpty()) {
            sb.append(" · ");
        }
        sb.append(label).append(' ').append(count);
    }

    private RepoCardView full(int rank, String rankChange, RankTrend trend, List<BadgeView> badges,
                              String todayStars, String totalStars, String age, String streak,
                              String fullName, String hook, String oneLiner, String easy,
                              String reason, String evidence, String detail) {
        return card(CardKind.FULL, rank, rankChange, trend, badges, todayStars, totalStars, age, streak, fullName,
                null, hook, oneLiner, easy, reason, evidence, detail, null);
    }

    private RepoCardView change(int rank, String rankChange, RankTrend trend, String todayStars, String totalStars,
                                String age, String streak, String fullName, String releaseLabel, String changeSummary) {
        return card(CardKind.CHANGE, rank, rankChange, trend, List.of(TOP10), todayStars, totalStars, age, streak,
                fullName, releaseLabel, null, null, null, null, null, null, changeSummary);
    }

    private RepoCardView shortLine(int rank, String rankChange, RankTrend trend, List<BadgeView> badges,
                                   String todayStars, String totalStars, String age, String streak, String fullName) {
        return card(CardKind.SHORT, rank, rankChange, trend, badges, todayStars, totalStars, age, streak, fullName,
                null, null, null, null, null, null, null, null);
    }

    private RepoCardView unanalyzed(int rank, List<BadgeView> badges, String todayStars, String totalStars,
                                    String fullName) {
        boolean isNew = badges.contains(NEW);
        return card(CardKind.UNANALYZED, rank, isNew ? "첫 등장" : "다시 등장", isNew ? RankTrend.NEW : RankTrend.REENTRY,
                badges, todayStars, totalStars, null, null, fullName,
                null, null, null, null, null, null, null, null);
    }

    private RepoCardView card(CardKind kind, int rank, String rankChange, RankTrend trend, List<BadgeView> badges,
                              String todayStars, String totalStars, String age, String streak, String fullName,
                              String releaseLabel, String hook, String oneLiner, String easy, String reason,
                              String evidence, String detail, String changeSummary) {
        String anchorId = fullName.replace("/", "--");
        return new RepoCardView(
                kind, fullName, "https://github.com/" + fullName, anchorId,
                baseUrl + "/archive/" + DATE + "#" + anchorId,
                "/repos/" + fullName,
                rank, rank + "위", rankChange, trend, badges, todayStars, totalStars, age, streak,
                releaseLabel, hook, oneLiner, easy, reason, evidence, detail, changeSummary);
    }

    // ── archive (W8) ──────────────────────────────────────────

    /** 5일치, 최신순. */
    public ArchiveListView archiveList() {
        String[] weekdays = {"수", "화", "월", "일", "토"};
        String[] headlines = {
                "4년 차 린터가 하루 만에 1위로 올라섰어요",
                "오늘의 1위: bigcorp/fast-db",
                "브라우저를 조종하는 AI가 1위에",
                "주말에도 꾸준한 데이터베이스",
                "생긴 지 3일 된 신인의 질주"};
        int[][] counts = {{4, 4, 2}, {5, 2, 3}, {6, 0, 4}, {3, 1, 0}, {7, 3, 3}};
        List<ArchiveItemView> items = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            LocalDate date = DATE.minusDays(i);
            int[] c = counts[i];
            items.add(new ArchiveItemView(
                    date,
                    String.format(Locale.ROOT, "%d월 %d일 (%s)", date.getMonthValue(), date.getDayOfMonth(), weekdays[i]),
                    "/archive/" + date,
                    headlines[i],
                    c[0] + c[1] + c[2],
                    countSummary(c[0], c[1], c[2])));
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

    // ── repo (W10) ────────────────────────────────────────────

    /** 전체 소개를 받은 적이 있는 레포. */
    public RepoPageView repoWithIntro() {
        RepoCardView latest = digestFull().top10().getFirst();
        return new RepoPageView(
                latest.fullName(), latest.githubUrl(), "45.2k", "4년 차",
                latest, "11/25",
                List.of(
                        history(DATE, "1위", "전체 소개", latest.anchorId()),
                        history(DATE.minusDays(1), "3위", "짧은 소개", latest.anchorId()),
                        history(DATE.minusDays(5), "7위", "전체 소개", latest.anchorId())));
    }

    /** 전체 소개를 받은 적이 없는 레포 (짧은 소개 이력만). */
    public RepoPageView repoNoIntro() {
        String fullName = "classic/steady";
        String anchorId = "classic--steady";
        return new RepoPageView(
                fullName, "https://github.com/" + fullName, "88.1k", "6년 차",
                null, null,
                List.of(
                        history(DATE, "4위", "짧은 소개", anchorId),
                        history(DATE.minusDays(1), "3위", "짧은 소개", anchorId)));
    }

    public RepoPageView repo(String scenario) {
        return switch (scenario) {
            case "with-intro" -> repoWithIntro();
            case "no-intro" -> repoNoIntro();
            default -> throw unknown("repo", scenario);
        };
    }

    private static IntroHistoryView history(LocalDate date, String rankLabel, String volumeLabel, String anchorId) {
        return new IntroHistoryView(date, date.getMonthValue() + "/" + date.getDayOfMonth(), rankLabel, volumeLabel,
                "/archive/" + date + "#" + anchorId);
    }

    // ── form (W1, W2) ─────────────────────────────────────────

    public SubscribeForm form(String scenario) {
        return switch (scenario) {
            case "blank" -> SubscribeForm.blank();
            case "invalid-email" -> new SubscribeForm("not-an-email", true);
            case "consent-required" -> new SubscribeForm("reader@example.com", false);
            default -> throw unknown("form", scenario);
        };
    }

    /** form 시나리오에 맞는 {@code errors} 값. */
    public Set<SubscribeError> formErrors(String scenario) {
        return switch (scenario) {
            case "blank" -> EnumSet.noneOf(SubscribeError.class);
            case "invalid-email" -> EnumSet.of(SubscribeError.INVALID_EMAIL);
            case "consent-required" -> EnumSet.of(SubscribeError.CONSENT_REQUIRED);
            default -> throw unknown("form", scenario);
        };
    }

    // ── alert (mail/operator-alert.txt) ───────────────────────

    public OperatorAlertView alert(AlertType type) {
        String message = switch (type) {
            case COLLECT_FAILED -> "Trending에서 레포 7개만 읽었어요(10개 미만). 오늘은 분석과 발송을 하지 않아요.";
            case COLLECT_MISSED -> "05:05까지 수집을 시작하지 못했어요. 오늘은 건너뛰어요.";
            case SEND_MISSED -> "08:05까지 발송을 시작하지 못했어요. 오늘 메일은 보내지 않아요.";
            case SEND_INTERRUPTED -> "발송 도중 서버가 멈췄어요. 구독자 120명 중 45명에게 보냈고, 남은 구독자에게는 보내지 않아요.";
            case AI_COST_LIMIT -> "오늘 AI 비용이 $5.02로 한도($5)를 넘었어요. 남은 레포 3개는 짧은 소개로 바꿨어요.";
        };
        return new OperatorAlertView(type, type.label(), DATE, message);
    }

    /** 시나리오 이름은 AlertType 이름의 소문자·하이픈 형태 (예: {@code collect-failed}). */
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

    private static IllegalArgumentException unknown(String target, String scenario) {
        return new UnknownScenarioException(target, scenario);
    }

    /** 없는 시나리오 이름. */
    public static final class UnknownScenarioException extends IllegalArgumentException {
        public UnknownScenarioException(String target, String scenario) {
            super(target + "에 '" + scenario + "' 시나리오가 없습니다");
        }
    }
}
