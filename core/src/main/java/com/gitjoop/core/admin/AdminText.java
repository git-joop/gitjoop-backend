package com.gitjoop.core.admin;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.delivery.DeliveryCount;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.trending.TrendingSnapshot;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import org.jspecify.annotations.Nullable;

final class AdminText {

    static final String NO_RECORD = "기록 없음";

    static final String NOT_COLLECTED = "수집 전";
    static final String NOT_SENT = "발송 전";
    static final String ZERO_COST = "$0.00";

    private static final DateTimeFormatter HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter ANALYZED_AT = DateTimeFormatter.ofPattern("M/d HH:mm");
    private static final String SEPARATOR = " · ";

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
}
