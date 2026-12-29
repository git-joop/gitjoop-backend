package com.gitjoop.core.admin;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.delivery.DeliveryCount;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.DescriptionCallStatus;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.trending.TrendingSnapshot;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

final class AdminText {

    static final String NO_RECORD = "기록 없음";

    static final String NOT_COLLECTED = "수집 전";
    static final String NOT_SENT = "발송 전";
    static final String ZERO_COST = "$0.00";

    private static final int NOT_COLLECTED_DATES = 3;
    private static final DateTimeFormatter HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter ANALYZED_AT = DateTimeFormatter.ofPattern("M/d HH:mm");
    private static final String SEPARATOR = " · ";
    private static final String NO_REFUSAL_CATEGORY = "분류 없음";
    private static final String FALLBACK_SUFFIX = " (거절 뒤 다시 요청)";

    private AdminText() {}

    static String statusLabel(DailyRunStatus status, boolean sendInterrupted) {
        return switch (status) {
            case COLLECTING -> "수집 중";
            case SELECTING -> "선별 중";
            case FETCHING_DETAIL -> "상세 수집 중";
            case ANALYZING -> "AI 분석 중";
            case READY -> "발송 대기";
            case SENDING -> "발송 중";
            case SENT -> sendInterrupted ? "발송 끝 (중단)" : "발송 끝";
            case COLLECT_FAILED -> "수집 실패";
            case MISSED -> "수집 놓침";
            case SEND_MISSED -> "발송 놓침";
        };
    }

    static String collectSummary(@Nullable TrendingSnapshot snapshot) {
        if (snapshot == null) {
            return NOT_COLLECTED;
        }
        if (snapshot.isSuccess()) {
            return "성공 (" + snapshot.getEntryCount() + "개)";
        }
        String reason = snapshot.getFailureReason();
        return reason == null || reason.isBlank() ? "실패" : "실패: " + reason;
    }

    static String kindLabel(EntryKind kind) {
        return switch (kind) {
            case FIRST -> "처음 들어온 저장소";
            case RETURNED -> "다시 돌아온 저장소";
            case STAYING -> "계속 있는 저장소";
        };
    }

    static String volumeLabel(IntroVolume volume) {
        return switch (volume) {
            case FULL -> "전체 소개";
            case RETURN -> "다시 돌아온 소개";
            case LINE -> "계속 있는 저장소 한 줄";
            case SHORT -> "짧은 소개";
        };
    }

    static @Nullable String skipLabel(EntryKind kind, AnalysisStatus status) {
        if (kind == EntryKind.STAYING) {
            return "계속 있는 저장소라 AI를 부르지 않아요";
        }
        if (status == AnalysisStatus.NO_CHANGE) {
            return "마지막 소개일 이후 변화가 없어 AI를 부르지 않았어요";
        }
        return null;
    }

    static String shortReasonLabel(ShortReason reason) {
        return switch (reason) {
            case DETAIL_FAILED -> "상세 수집 실패";
            case AI_FAILED -> "AI 실패";
            case DEADLINE_PASSED -> "마감";
            case COST_LIMIT -> "비용 한도";
        };
    }

    static @Nullable String shortReasons(Map<ShortReason, Long> counts) {
        StringJoiner joiner = new StringJoiner(SEPARATOR);
        for (ShortReason reason : ShortReason.values()) {
            long count = counts.getOrDefault(reason, 0L);
            if (count > 0) {
                joiner.add(shortReasonLabel(reason) + " " + count);
            }
        }
        return joiner.length() == 0 ? null : joiner.toString();
    }

    static @Nullable String cost(@Nullable BigDecimal usd) {
        return usd == null ? null : usdText(usd);
    }

    static String dayCost(@Nullable BigDecimal usd) {
        return usd == null ? ZERO_COST : usdText(usd);
    }

    private static String usdText(BigDecimal usd) {
        return "$" + usd.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    static String count(@Nullable Long count, String unit) {
        return count == null ? NO_RECORD : count + unit;
    }

    static String recordedCost(@Nullable BigDecimal usd) {
        return usd == null ? NO_RECORD : usdText(usd);
    }

    static String todayMail(@Nullable DailyRunStatus status, boolean sendInterrupted) {
        if (status == null) {
            return NO_RECORD;
        }
        if (status == DailyRunStatus.SENT) {
            return sendInterrupted ? "보냄 (중단)" : "보냄";
        }
        return statusLabel(status, sendInterrupted);
    }

    static @Nullable String todayMailNote(@Nullable Instant sendStartedAt, boolean preview, long sent) {
        if (sendStartedAt == null) {
            return null;
        }
        return HOUR_MINUTE.format(sendStartedAt.atZone(CoreConfiguration.ZONE)) + SEPARATOR
                + (preview ? kindLabel(RecipientKind.OPERATOR) + " " : "") + sent + "통";
    }

    static String subscriberNote(@Nullable Long joined, @Nullable Long left) {
        if (joined == null && left == null) {
            return "최근 7일 " + NO_RECORD;
        }
        return "최근 7일 새 구독 " + count(joined, "") + SEPARATOR + "해지 " + count(left, "");
    }

    static String costNote(@Nullable BigDecimal today, BigDecimal limit) {
        return "오늘 " + recordedCost(today) + " / 한도 " + usdText(limit);
    }

    static String notCollectedNote(List<LocalDate> newestFirst) {
        if (newestFirst.isEmpty()) {
            return "수집 실패·놓침 없음";
        }
        String dates = newestFirst.stream()
                .limit(NOT_COLLECTED_DATES)
                .map(DisplayText::shortDateLabel)
                .collect(Collectors.joining(", "));
        String more = newestFirst.size() > NOT_COLLECTED_DATES ? " 외" : "";
        return "수집 실패·놓침 " + newestFirst.size() + "일 (" + dates + more + ")";
    }

    static String sendSummary(List<DeliveryCount> counts, DailyRunStatus status, boolean sendInterrupted) {
        List<String> parts = new ArrayList<>();
        for (RecipientKind kind : RecipientKind.values()) {
            long sent = 0;
            long failed = 0;
            long left = 0;
            boolean any = false;
            for (DeliveryCount c : counts) {
                if (c.recipientKind() != kind) {
                    continue;
                }
                any = true;
                if (c.status() == DeliveryStatus.SENT) {
                    sent += c.count();
                } else if (c.status() == DeliveryStatus.FAILED) {
                    failed += c.count();
                } else {
                    left += c.count();
                }
            }
            if (!any) {
                continue;
            }
            StringBuilder part =
                    new StringBuilder(kindLabel(kind)).append(' ').append(sent).append("통 보냄");
            if (failed > 0) {
                part.append(SEPARATOR).append("실패 ").append(failed);
            }
            if (left > 0) {
                part.append(SEPARATOR).append("남음 ").append(left);
            }
            parts.add(part.toString());
        }
        String body;
        if (!parts.isEmpty()) {
            body = String.join(SEPARATOR, parts);
        } else if (status == DailyRunStatus.SENT) {
            body = kindLabel(RecipientKind.SUBSCRIBER) + " 0통 보냄";
        } else {
            body = NOT_SENT;
        }
        return sendInterrupted ? "중단" + SEPARATOR + body : body;
    }

    private static String kindLabel(RecipientKind kind) {
        return switch (kind) {
            case SUBSCRIBER -> "구독자";
            case OPERATOR -> "미리보기";
        };
    }

    static String alert(String key, Instant alertedAt) {
        return key + " " + HOUR_MINUTE.format(alertedAt.atZone(CoreConfiguration.ZONE));
    }

    static @Nullable String analyzedAt(@Nullable Instant at) {
        return at == null ? null : ANALYZED_AT.format(at.atZone(CoreConfiguration.ZONE));
    }

    static String descriptionStatus(
            @Nullable LocalDate currentDate,
            @Nullable DescriptionCallStatus lastCallStatus,
            @Nullable LocalDate lastCallDate) {
        if (currentDate != null) {
            String label = "있음 " + DisplayText.shortDateLabel(currentDate);
            if (lastCallStatus == DescriptionCallStatus.FAILED) {
                return label + SEPARATOR + "마지막 시도 실패";
            }
            if (lastCallStatus == DescriptionCallStatus.SKIPPED_COST) {
                return label + SEPARATOR + "한도로 미룸";
            }
            return label;
        }
        if (lastCallStatus == null || lastCallDate == null || lastCallStatus == DescriptionCallStatus.OK) {
            return "없음";
        }
        String date = DisplayText.shortDateLabel(lastCallDate);
        return lastCallStatus == DescriptionCallStatus.FAILED ? "실패 " + date : "한도로 미룸 " + date;
    }

    static String imageLabel(@Nullable Boolean hidden) {
        if (hidden == null) {
            return "없음";
        }
        return hidden ? "숨김" : "있음";
    }

    static @Nullable String infoFail(int streak) {
        return streak > 0 ? streak + "일째 못 받음" : null;
    }

    static String categoryLabel(DescriptionCategory category) {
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

    static String correctionStatus(@Nullable LocalDate categoryDate, @Nullable LocalDate summaryDate) {
        if (categoryDate == null && summaryDate == null) {
            return "지금은 두 칸 모두 AI 값이에요.";
        }
        StringJoiner fields = new StringJoiner(", ", "운영자가 고친 값: ", "");
        if (categoryDate != null) {
            fields.add("분류(" + DisplayText.shortDateLabel(categoryDate) + ")");
        }
        if (summaryDate != null) {
            fields.add("한 문장 설명(" + DisplayText.shortDateLabel(summaryDate) + ")");
        }
        return fields.toString();
    }

    static @Nullable String summaryError(CorrectionResult result) {
        return switch (result) {
            case SUMMARY_BLANK -> "한 문장 설명을 적어 주세요.";
            case SUMMARY_TOO_LONG -> "한 문장 설명은 " + AdminRepoCorrectionService.SUMMARY_MAX_CHARS + "자까지 적을 수 있어요.";
            case SAVED, NO_DESCRIPTION -> null;
        };
    }

    static String kindLabel(DescriptionKind kind) {
        return switch (kind) {
            case NEW -> "새로 만들기";
            case REWRITE -> "고쳐 쓰기";
            case ADMIN -> "관리자 다시 만들기";
        };
    }

    static String kindLabel(DescriptionCallKind kind) {
        return switch (kind) {
            case NEW -> "새로 만들기";
            case JUDGE -> "고쳐 쓸지 판단";
            case REWRITE -> "고쳐 쓰기";
            case ADMIN -> "관리자 다시 만들기";
        };
    }

    static String statusLabel(DescriptionCallStatus status) {
        return switch (status) {
            case OK -> "성공";
            case FAILED -> "실패";
            case SKIPPED_COST -> "한도로 미룸";
        };
    }

    static @Nullable String judgement(@Nullable Boolean affects, @Nullable String reason) {
        if (affects == null) {
            return null;
        }
        String label = affects ? "영향 있음" : "영향 없음";
        return reason == null || reason.isBlank() ? label : label + ": " + reason;
    }

    static @Nullable String refusal(
            @Nullable String refusalModel, @Nullable String category, @Nullable String explanation) {
        if (refusalModel == null) {
            return null;
        }
        String text = refusalModel + " 거절" + SEPARATOR
                + (category == null || category.isBlank() ? NO_REFUSAL_CATEGORY : category);
        return explanation == null || explanation.isBlank() ? text : text + SEPARATOR + explanation;
    }

    static @Nullable String callRefusal(
            @Nullable String model, boolean refused, @Nullable String category, @Nullable String explanation) {
        return refused ? refusal(model, category, explanation) : null;
    }

    static @Nullable String callModel(@Nullable String model, boolean fallback) {
        if (model == null) {
            return null;
        }
        return fallback ? model + FALLBACK_SUFFIX : model;
    }
}
