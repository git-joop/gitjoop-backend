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

/**
 * 관리 화면 표시 문구 (04-ui-design.md §11.3, 05-tickets.md §10.2 주석). 템플릿은 이 값을 출력만 한다.
 * 모든 함수는 상태가 없고, 시각은 KST로 보여 준다.
 */
final class AdminText {

    /** 행이 없는 날의 상태 라벨. */
    static final String NO_RECORD = "기록 없음";

    static final String NOT_COLLECTED = "수집 전";
    static final String NOT_SENT = "발송 전";
    static final String ZERO_COST = "$0.00";

    private static final DateTimeFormatter HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter ANALYZED_AT = DateTimeFormatter.ofPattern("M/d HH:mm");
    private static final String SEPARATOR = " · ";

    private AdminText() {}

    /** 상태 라벨 (§11.3). {@code SENT}이고 발송이 중단됐으면 "발송 끝 (중단)". */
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

    /** "성공 (25개)" / "실패: {failure_reason}" / "수집 전"(스냅샷 없음). 실패 이유가 비어 있으면 "실패". */
    static String collectSummary(TrendingSnapshot snapshot) {
        if (snapshot == null) {
            return NOT_COLLECTED;
        }
        if (snapshot.isSuccess()) {
            return "성공 (" + snapshot.getEntryCount() + "개)";
        }
        String reason = snapshot.getFailureReason();
        return reason == null || reason.isBlank() ? "실패" : "실패: " + reason;
    }

    /** 짧은 소개 사유 라벨: "상세 수집 실패" / "AI 실패" / "마감" / "비용 한도". */
    static String shortReasonLabel(ShortReason reason) {
        return switch (reason) {
            case DETAIL_FAILED -> "상세 수집 실패";
            case AI_FAILED -> "AI 실패";
            case DEADLINE_PASSED -> "마감";
            case COST_LIMIT -> "비용 한도";
        };
    }

    /** "AI 실패 1 · 비용 한도 2" (사유 enum 순서). 사유가 하나도 없으면 null. */
    static String shortReasons(Map<ShortReason, Long> counts) {
        StringJoiner joiner = new StringJoiner(SEPARATOR);
        for (ShortReason reason : ShortReason.values()) {
            long count = counts.getOrDefault(reason, 0L);
            if (count > 0) {
                joiner.add(shortReasonLabel(reason) + " " + count);
            }
        }
        return joiner.length() == 0 ? null : joiner.toString();
    }

    /** "$1.23" (소수 둘째 자리 반올림). null이면 null. */
    static String cost(BigDecimal usd) {
        return usd == null ? null : "$" + usd.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** 그날 AI 비용: 비용이 없으면 "$0.00". */
    static String dayCost(BigDecimal usd) {
        return usd == null ? ZERO_COST : cost(usd);
    }

    /**
     * 발송 결과. 받는 사람 종류마다 "구독자 12통 보냄 · 실패 1", "미리보기 1통 보냄"처럼 보낸 수와(0이 아니면) 실패·아직 안 보낸
     * 수("남음 n": {@code PENDING}·{@code SENDING})를 적고, 발송 행이 없으면 "발송 전"(그날이 {@code SENT}면 "구독자 0통 보냄").
     * 발송이 중단됐으면 앞에 "중단 · ".
     */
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

    /** "STEP_FAILED:ANALYZING 06:12" (KST 시:분). */
    static String alert(String key, Instant alertedAt) {
        return key + " " + HOUR_MINUTE.format(alertedAt.atZone(CoreConfiguration.ZONE));
    }

    /** "12/3 06:41" (KST). null이면 null. */
    static String analyzedAt(Instant at) {
        return at == null ? null : ANALYZED_AT.format(at.atZone(CoreConfiguration.ZONE));
    }
}
