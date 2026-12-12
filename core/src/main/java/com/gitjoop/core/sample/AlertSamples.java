package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.DATE;
import static com.gitjoop.core.sample.SampleCommon.unknown;

import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.view.OperatorAlertView;
import java.util.Locale;

public final class AlertSamples {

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
            case REPO_INFO_FAILED -> "레포 정보를 하나도 받지 못했습니다. 대상 120개. 첫 실패 이유: RepoInfoClientException";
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
}
