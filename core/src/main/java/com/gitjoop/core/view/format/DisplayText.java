package com.gitjoop.core.view.format;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.RankTrend;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * 메일·웹 공용 표시 문구 (04-ui-design.md §5, 05-tickets.md §3). 템플릿은 이 값을 출력만 한다.
 * 모든 함수는 상태가 없고, 날짜는 KST 달력 날짜로 계산한다.
 */
public final class DisplayText {

    /** 순위 변화 표기와 색 고르기용 방향. */
    public record RankChange(String label, RankTrend trend) {}

    private DisplayText() {}

    // ── 순위 (§5.2) ────────────────────────────────

    /** "3위" */
    public static String rankLabel(int rank) {
        return rank + "위";
    }

    /**
     * 직전 수집 순위와 비교한 변화 (04-ui-design.md §5.2): 오름 "▲3", 내림 "▼2", 그대로 "–".
     * 직전 순위가 없으면(직전 수집에 없던 레포, 첫 성공 수집한 날) 표시하지 않으므로 null을 돌려준다.
     */
    public static RankChange rankChange(Integer previousRank, int rank) {
        if (previousRank == null) {
            return null;
        }
        if (previousRank == rank) {
            return new RankChange("–", RankTrend.SAME);
        }
        return previousRank > rank
                ? new RankChange("▲" + (previousRank - rank), RankTrend.UP)
                : new RankChange("▼" + (rank - previousRank), RankTrend.DOWN);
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

    // ── 소개 분량 ─────────────────────────────────────────────

    /** "전체 소개" / "짧은 소개" (W10 소개 이력) */
    public static String volumeLabel(IntroVolume volume) {
        return switch (volume) {
            case FULL -> "전체 소개";
            case SHORT -> "짧은 소개";
        };
    }

    // ── 제목·미리보기 문구 (F-031, DEC-22) ─────────────────────

    /** "[깃줍] 11/25 오늘 주운 레포 10개" */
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
            } else if (isReleaseEvidence(id)) {
                String tag = releaseTag(id);
                if (tag.isEmpty()) {
                    continue;
                }
                LocalDate published = releaseDates.get(tag);
                joiner.add(tag + " 릴리스" + (published == null ? "" : " (" + shortDateLabel(published) + ")"));
            }
        }
        return joiner.length() == 0 ? null : joiner.toString();
    }

    /**
     * {@code evidenceIds}(JSON 문자열 배열) 중 릴리스 근거의 태그만, 나온 순서대로. {@link #evidenceText}가 발행일을 찾는
     * 태그와 같다(digest 조립이 그날 필요한 릴리스만 읽게, BE-026).
     */
    public static List<String> releaseTags(String evidenceIdsJson) {
        if (evidenceIdsJson == null) {
            return List.of();
        }
        return JsonStrings.parseArray(evidenceIdsJson).stream()
                .map(String::strip)
                .filter(DisplayText::isReleaseEvidence)
                .map(DisplayText::releaseTag)
                .filter(tag -> !tag.isEmpty())
                .toList();
    }

    private static boolean isReleaseEvidence(String id) {
        return id.regionMatches(true, 0, EVIDENCE_RELEASE_PREFIX, 0, EVIDENCE_RELEASE_PREFIX.length());
    }

    private static String releaseTag(String releaseEvidenceId) {
        return releaseEvidenceId.substring(EVIDENCE_RELEASE_PREFIX.length()).strip();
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
