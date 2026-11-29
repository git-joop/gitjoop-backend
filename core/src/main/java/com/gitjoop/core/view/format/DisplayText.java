package com.gitjoop.core.view.format;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.BadgeView;
import com.gitjoop.core.view.RankTrend;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * 메일·웹 공용 표시 문구 (04-ui-design.md §5, 05-tickets.md §3). 템플릿은 이 값을 출력만 한다.
 * 모든 함수는 상태가 없고, 날짜는 KST 달력 날짜로 계산한다.
 */
public final class DisplayText {

    public static final BadgeView BADGE_TOP10 = new BadgeView("TOP10", "탑10");
    public static final BadgeView BADGE_NEW = new BadgeView("NEW", "신규");
    public static final BadgeView BADGE_REENTRY = new BadgeView("REENTRY", "재등장");

    /** 순위 변화 표기와 색 고르기용 방향. */
    public record RankChange(String label, RankTrend trend) {}

    private DisplayText() {}

    // ── 순위·배지 (§5.1, §5.2) ────────────────────────────────

    /** "3위" */
    public static String rankLabel(int rank) {
        return rank + "위";
    }

    /**
     * 직전 수집 순위와 비교한 변화. 신규 진입은 "첫 등장", 재등장은 "다시 등장"이 순위 비교보다 먼저다.
     * 새 레포가 아닌데 직전 순위가 없으면(정상 흐름에서는 없음) "–"로 둔다.
     */
    public static RankChange rankChange(Integer previousRank, int rank, boolean newEntry, boolean reentry) {
        if (newEntry) {
            return new RankChange("첫 등장", RankTrend.NEW);
        }
        if (reentry) {
            return new RankChange("다시 등장", RankTrend.REENTRY);
        }
        if (previousRank == null || previousRank == rank) {
            return new RankChange("–", RankTrend.SAME);
        }
        return previousRank > rank
                ? new RankChange("▲" + (previousRank - rank), RankTrend.UP)
                : new RankChange("▼" + (rank - previousRank), RankTrend.DOWN);
    }

    /** 탑10 → 신규/재등장 순서. */
    public static List<BadgeView> badges(boolean top10, boolean newEntry, boolean reentry) {
        List<BadgeView> badges = new ArrayList<>(2);
        if (top10) {
            badges.add(BADGE_TOP10);
        }
        if (newEntry) {
            badges.add(BADGE_NEW);
        } else if (reentry) {
            badges.add(BADGE_REENTRY);
        }
        return List.copyOf(badges);
    }

    // ── 숫자 (§5.3) ──────────────────────────────────────────

    /** 오늘 받은 스타: "+1,234" */
    public static String todayStars(int stars) {
        return (stars < 0 ? "" : "+") + thousands(stars);
    }

    /** 총 스타: 10,000 미만은 "5,678", 이상은 "45.2k"(소수 첫째 자리, 버림). */
    public static String totalStars(int stars) {
        if (stars < 10_000) {
            return thousands(stars);
        }
        BigDecimal k = BigDecimal.valueOf(stars).divide(BigDecimal.valueOf(1000), 1, RoundingMode.DOWN);
        return k.toPlainString() + "k";
    }

    /**
     * 레포 나이. {@code on} 날짜(KST) 기준으로 30일 이내 "생긴 지 n일"(최소 1), 1년 미만 "n개월 차", 이상 "n년 차".
     * 개월·년은 채운 기간(버림)이다. 생성일을 모르면 null.
     */
    public static String ageLabel(Instant githubCreatedAt, LocalDate on) {
        if (githubCreatedAt == null || on == null) {
            return null;
        }
        LocalDate created = githubCreatedAt.atZone(CoreConfiguration.ZONE).toLocalDate();
        long days = ChronoUnit.DAYS.between(created, on);
        if (days <= 30) {
            return "생긴 지 " + Math.max(1, days) + "일";
        }
        Period period = Period.between(created, on);
        if (period.getYears() >= 1) {
            return period.getYears() + "년 차";
        }
        return Math.max(1, period.getMonths()) + "개월 차";
    }

    /** 연속 탑10: 탑10이 아니면 null, 1일 이하면 "오늘 처음 탑10", 그 밖에는 "n일 연속 탑10". */
    public static String streakLabel(boolean top10, int streakDays) {
        if (!top10) {
            return null;
        }
        return streakDays <= 1 ? "오늘 처음 탑10" : streakDays + "일 연속 탑10";
    }

    /** "새 릴리스 v2.1.0". 태그를 모르면 null. */
    public static String releaseLabel(String tag) {
        return isBlank(tag) ? null : "새 릴리스 " + tag;
    }

    // ── 날짜 (§5.3) ──────────────────────────────────────────

    /** "11월 25일 (수)" */
    public static String dateLabel(LocalDate date) {
        return date.getMonthValue() + "월 " + date.getDayOfMonth() + "일 ("
                + date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")";
    }

    /** "11/25" */
    public static String shortDateLabel(LocalDate date) {
        return date.getMonthValue() + "/" + date.getDayOfMonth();
    }

    // ── 소개 분량·섹션 ────────────────────────────────────────

    /** "전체 소개" / "변화 소개" / "짧은 소개" */
    public static String volumeLabel(IntroVolume volume) {
        return switch (volume) {
            case FULL -> "전체 소개";
            case CHANGE -> "변화 소개";
            case SHORT -> "짧은 소개";
        };
    }

    /** "탑10 6 · 새로 등장 4 · 계속 머무는 2". 0인 섹션은 뺀다. */
    public static String countSummary(int top10Count, int newCount, int stayingCount) {
        StringJoiner joiner = new StringJoiner(" · ");
        if (top10Count > 0) {
            joiner.add("탑10 " + top10Count);
        }
        if (newCount > 0) {
            joiner.add("새로 등장 " + newCount);
        }
        if (stayingCount > 0) {
            joiner.add("계속 머무는 " + stayingCount);
        }
        return joiner.toString();
    }

    // ── 제목·미리보기 문구 (F-031, DEC-22) ─────────────────────

    /** "[깃줍] 11/25 오늘 주운 레포 12개" */
    public static String subject(String siteName, LocalDate date, int totalCount) {
        return "[" + siteName + "] " + shortDateLabel(date) + " 오늘 주운 레포 " + totalCount + "개";
    }

    /** Trending 1위의 hook이 있으면 hook, 없으면 "오늘의 1위: owner/name". */
    public static String preheader(String firstHook, String firstFullName) {
        return isBlank(firstHook) ? "오늘의 1위: " + firstFullName : firstHook;
    }

    // ── 근거 문구 (planning/03 §4.4) ──────────────────────────

    /** 근거 ID: README 변화 */
    public static final String EVIDENCE_README = "readme";
    /** 근거 ID: CHANGELOG 변화 */
    public static final String EVIDENCE_CHANGELOG = "changelog";
    /** 근거 ID 접두어: 릴리스 노트. 예: {@code release:v2.0.0} */
    public static final String EVIDENCE_RELEASE_PREFIX = "release:";

    /**
     * {@code evidenceIds}(JSON 문자열 배열) → "v2.0.0 릴리스 (11/24), README 업데이트".
     * ID는 {@code release:{tag}}, {@code readme}, {@code changelog} 세 종류다. 모르는 ID는 건너뛰고,
     * 남는 것이 없으면 null.
     *
     * @param releaseDates 태그 → 발행일(KST 날짜). 없는 태그는 날짜 없이 "v2.0.0 릴리스"로 쓴다.
     */
    public static String evidenceText(String evidenceIdsJson, Map<String, LocalDate> releaseDates) {
        List<String> ids = JsonStrings.parseArray(evidenceIdsJson);
        StringJoiner joiner = new StringJoiner(", ");
        for (String raw : ids) {
            String id = raw.strip();
            if (id.equalsIgnoreCase(EVIDENCE_README)) {
                joiner.add("README 업데이트");
            } else if (id.equalsIgnoreCase(EVIDENCE_CHANGELOG)) {
                joiner.add("CHANGELOG 업데이트");
            } else if (id.regionMatches(true, 0, EVIDENCE_RELEASE_PREFIX, 0, EVIDENCE_RELEASE_PREFIX.length())) {
                String tag = id.substring(EVIDENCE_RELEASE_PREFIX.length()).strip();
                if (tag.isEmpty()) {
                    continue;
                }
                LocalDate published = releaseDates.get(tag);
                joiner.add(tag + " 릴리스" + (published == null ? "" : " (" + shortDateLabel(published) + ")"));
            }
        }
        return joiner.length() == 0 ? null : joiner.toString();
    }

    // ── 공용 ─────────────────────────────────────────────────

    /** "owner--name" (02-architecture.md §5.1) */
    public static String anchorId(String owner, String name) {
        return owner + "--" + name;
    }

    private static String thousands(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
