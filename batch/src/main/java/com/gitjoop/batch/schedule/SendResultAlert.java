package com.gitjoop.batch.schedule;

import com.gitjoop.batch.schedule.DailyRunTransitions.SendFinish;
import com.gitjoop.core.delivery.DeliveryFailure;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.delivery.SendQuota;
import com.gitjoop.core.port.AlertType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

record SendResultAlert(AlertType type, String message) {

    static final int MAX_LISTED = 20;
    static final int MAX_REASON = 70;

    private static final String UNKNOWN_REASON = "이유가 기록되지 않았습니다.";

    static Optional<SendResultAlert> of(SendReport report) {
        if (report.finish() == SendFinish.NOT_SENDING) {
            return Optional.empty();
        }
        List<DeliveryFailure> failures = report.failures();
        List<DeliveryFailure> others =
                failures.stream().filter(failure -> quotaOf(failure).isEmpty()).toList();
        if (report.finish() == SendFinish.INTERRUPTED) {
            String counts = "발송이 끝까지 진행되지 못했습니다(앱 종료 또는 오류). 보냄 " + report.sent() + "통, 실패 " + failures.size()
                    + "통, 결과를 모름 " + report.sending() + "통, 보내지 않음 " + report.pending()
                    + "통. 남은 구독자에게는 그날 보내지 않습니다.";
            return Optional.of(new SendResultAlert(AlertType.SEND_INTERRUPTED, counts + failureList(others)));
        }
        Optional<SendQuota> quota =
                failures.stream().flatMap(failure -> quotaOf(failure).stream()).findFirst();
        if (quota.isPresent()) {
            return Optional.of(new SendResultAlert(
                    AlertType.MAIL_QUOTA_EXCEEDED, quotaMessage(quota.get(), report.sent(), failures.size(), others)));
        }
        if (failures.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new SendResultAlert(
                AlertType.SEND_FAILED,
                "보냄 " + report.sent() + "통, 실패 " + failures.size() + "통." + failureList(failures)));
    }

    private static String quotaMessage(SendQuota quota, long sent, int failed, List<DeliveryFailure> others) {
        String counts = "Resend의 " + quota.label() + " 발송 한도를 넘어 남은 발송을 멈췄습니다. 보냄 " + sent + "통, 한도 때문에 못 보냄 "
                + (failed - others.size()) + "통.";
        String otherCount = others.isEmpty() ? "" : " 다른 이유로 실패 " + others.size() + "통.";
        return counts + otherCount + failureList(others)
                + "\n못 보낸 메일은 다시 보내지 않고, 다음 날은 평소대로 시도합니다. Resend 요금제를 확인해 주세요.";
    }

    private static Optional<SendQuota> quotaOf(DeliveryFailure failure) {
        return SendQuota.ofFailureReason(failure.reason());
    }

    private static String failureList(List<DeliveryFailure> failures) {
        if (failures.isEmpty()) {
            return "";
        }
        Map<String, List<DeliveryFailure>> byReason = failures.stream()
                .limit(MAX_LISTED)
                .collect(Collectors.groupingBy(
                        failure -> reasonOf(failure.reason()), LinkedHashMap::new, Collectors.toList()));
        List<String> lines = new ArrayList<>();
        byReason.forEach((reason, group) -> lines.add(recipients(group) + ": " + shorten(reason)));
        if (failures.size() > MAX_LISTED) {
            lines.add("외 " + (failures.size() - MAX_LISTED) + "명");
        }
        return "\n\n" + String.join("\n", lines);
    }

    private static String recipients(List<DeliveryFailure> group) {
        if (group.getFirst().recipientKind() == RecipientKind.OPERATOR) {
            return "운영자";
        }
        return group.stream()
                .map(failure -> String.valueOf(failure.subscriberId()))
                .collect(Collectors.joining(", ", "구독자 ", ""));
    }

    private static String reasonOf(@Nullable String reason) {
        return reason == null ? UNKNOWN_REASON : reason;
    }

    private static String shorten(String reason) {
        return reason.length() > MAX_REASON ? reason.substring(0, MAX_REASON) + "…" : reason;
    }
}
