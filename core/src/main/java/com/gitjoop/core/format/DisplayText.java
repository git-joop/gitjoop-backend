package com.gitjoop.core.format;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.TileView;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import org.jspecify.annotations.Nullable;

public final class DisplayText {

    public record RankChange(String label, RankTrend trend) {}

    private static final String NOASSERTION = "NOASSERTION";
    private static final String OTHER_LICENSE = "기타 라이선스";

    private DisplayText() {}

    public static String rankLabel(int rank) {
        return rank + "위";
    }

    public static @Nullable RankChange rankChange(@Nullable Integer previousRank, int rank) {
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

    public static String todayStars(int stars) {
        return (stars < 0 ? "" : "+") + thousands(stars);
    }

    public static String totalStars(int stars) {
        if (stars < 10_000) {
            return thousands(stars);
        }
        BigDecimal k = BigDecimal.valueOf(stars).divide(BigDecimal.valueOf(1000), 1, RoundingMode.DOWN);
        return k.toPlainString() + "k";
    }

    public static @Nullable String ageLabel(@Nullable Instant githubCreatedAt, @Nullable LocalDate on) {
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

    public static String dateLabel(LocalDate date) {
        return date.getMonthValue() + "월 " + date.getDayOfMonth() + "일 (" + weekdayLabel(date) + ")";
    }

    public static String weekdayLabel(LocalDate date) {
        return date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN);
    }

    public static String dayOfMonthLabel(LocalDate date) {
        return Integer.toString(date.getDayOfMonth());
    }

    public static String monthLabel(YearMonth month) {
        return month.getYear() + "년 " + month.getMonthValue() + "월";
    }

    public static String shortDateLabel(LocalDate date) {
        return date.getMonthValue() + "/" + date.getDayOfMonth();
    }

    public static String fullDateLabel(LocalDate date) {
        return date.getYear() + "년 " + monthDayLabel(date);
    }

    public static String monthDayLabel(LocalDate date) {
        return date.getMonthValue() + "월 " + date.getDayOfMonth() + "일";
    }

    public static String starCount(int stars) {
        return thousands(stars);
    }

    public static String asOfLabel(LocalDate date) {
        return fullDateLabel(date) + " 기준";
    }

    public static @Nullable String licenseLabel(@Nullable String spdx) {
        if (spdx == null || spdx.isBlank()) {
            return null;
        }
        return NOASSERTION.equals(spdx) ? OTHER_LICENSE : spdx;
    }

    public static String repoCount(int count) {
        return "저장소 " + count + "개";
    }

    public static String categoryLabel(DescriptionCategory category) {
        return switch (category) {
            case AI_LLM -> "AI·LLM";
            case DOCS -> "문서·글";
            case MEDIA -> "사진·미디어";
            case DEV_TOOLS -> "개발 도구";
            case AUTOMATION -> "자동화";
            case SECURITY -> "보안·암호";
            case COLLAB -> "협업";
            case OTHER -> "기타";
        };
    }

    public static String categoryCode(DescriptionCategory category) {
        return category.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static TileView tile(String owner, @Nullable DescriptionCategory category) {
        String letter =
                owner.isEmpty() ? "" : new String(Character.toChars(owner.codePointAt(0))).toUpperCase(Locale.ROOT);
        return new TileView(letter, categoryCode(category == null ? DescriptionCategory.OTHER : category));
    }

    public static String volumeLabel(IntroVolume volume) {
        return switch (volume) {
            case FULL, RETURN -> "전체 소개";
            case LINE, SHORT -> "짧은 소개";
        };
    }

    public static final String NO_NEW_PREHEADER = "오늘 탑10은 모두 계속 있던 저장소예요";
    public static final String ENTRY_TAG_RETURNED = "다시 왔어요";

    public static String subject(String siteName, LocalDate date, int newCount) {
        String head = "[" + siteName + "] " + shortDateLabel(date);
        return newCount > 0 ? head + " 오늘 주운 저장소 " + newCount + "개" : head + " 오늘은 새 저장소가 없어요";
    }

    public static String preheader(@Nullable String firstHook, @Nullable String firstFullName) {
        return firstHook == null || firstHook.isBlank() ? "오늘의 새 저장소: " + firstFullName : firstHook;
    }

    public static String countLabel(int newCount) {
        return newCount > 0 ? "오늘 주운 저장소 " + newCount + "개" : "오늘은 새 저장소가 없어요";
    }

    public static String archiveCountLabel(int newCount) {
        return newCount > 0 ? "새 저장소 " + newCount + "개" : "새 저장소 없음";
    }

    public static String dayLabel(LocalDate streakStartDate, LocalDate date) {
        return (ChronoUnit.DAYS.between(streakStartDate, date) + 1) + "일째";
    }

    public static @Nullable String rankMove(@Nullable Integer previousRank, int rank) {
        if (previousRank == null) {
            return null;
        }
        return previousRank == rank ? "순위 그대로" : previousRank + "위→" + rank + "위";
    }

    public static @Nullable String releaseLabel(@Nullable String tag) {
        return isBlank(tag) ? null : tag + " 릴리스";
    }

    public static @Nullable String versionLabel(
            @Nullable String version, @Nullable LocalDate date, LocalDate introDate) {
        if (date == null) {
            return isBlank(version) ? null : version;
        }
        String day = (date.getYear() == introDate.getYear() ? "" : date.getYear() + "/") + shortDateLabel(date);
        return isBlank(version) ? day : version + " (" + day + ")";
    }

    public static @Nullable String returnNote(
            @Nullable LocalDate lastIntroDate, @Nullable Integer returnCount, boolean hasReason) {
        if (lastIntroDate == null || returnCount == null) {
            return null;
        }
        String order = returnCount == 1 ? "처음으로" : returnCount + "번째로";
        String note = shortDateLabel(lastIntroDate) + " 이후 " + order + " 탑10에 돌아왔어요.";
        return hasReason ? note : note + " 이번에 돌아온 이유는 확인하지 못했어요.";
    }

    public static final String EVIDENCE_README = "readme";
    public static final String EVIDENCE_CHANGELOG = "changelog";
    public static final String EVIDENCE_RELEASE_PREFIX = "release:";
    public static final String EVIDENCE_CHANGELOG_PREFIX = "changelog:";

    public static @Nullable String evidenceText(String evidenceIdsJson, Map<String, LocalDate> releaseDates) {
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
            } else if (startsWithIgnoreCase(id, EVIDENCE_CHANGELOG_PREFIX)) {
                String entry = changelogEntryText(id.substring(EVIDENCE_CHANGELOG_PREFIX.length()));
                if (entry != null) {
                    joiner.add(entry);
                }
            }
        }
        return joiner.length() == 0 ? null : joiner.toString();
    }

    private static @Nullable String changelogEntryText(String dateAndVersion) {
        int separator = dateAndVersion.indexOf(':');
        String date = separator < 0 ? dateAndVersion : dateAndVersion.substring(0, separator);
        String version =
                separator < 0 ? "" : dateAndVersion.substring(separator + 1).strip();
        try {
            String label = " (" + shortDateLabel(LocalDate.parse(date.strip())) + ")";
            return "CHANGELOG" + (version.isEmpty() ? "" : " " + version) + label;
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }

    public static List<String> releaseTags(@Nullable String evidenceIdsJson) {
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
        return startsWithIgnoreCase(id, EVIDENCE_RELEASE_PREFIX);
    }

    private static boolean startsWithIgnoreCase(String id, String prefix) {
        return id.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    private static String releaseTag(String releaseEvidenceId) {
        return releaseEvidenceId.substring(EVIDENCE_RELEASE_PREFIX.length()).strip();
    }

    public static String anchorId(String owner, String name) {
        return owner + "--" + name;
    }

    private static String thousands(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    static boolean isBlank(@Nullable String s) {
        return s == null || s.isBlank();
    }
}
