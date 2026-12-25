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
            case SEND_INTERRUPTED ->
                "발송이 끝까지 진행되지 못했습니다(앱 종료 또는 오류). 보냄 50통, 실패 1통, 결과를 모름 1통, 보내지 않음 48통. 남은 구독자에게는 그날 보내지 않습니다.\n\n"
                        + "구독자 31: 정기 메일을 보내지 못했습니다. (MailSendException ← ResourceAccessException)";
            case SEND_FAILED -> """
                보냄 97통, 실패 3통.

                구독자 12, 15: 정기 메일을 보내지 못했습니다. (MailSendException ← ResourceAccessException)
                구독자 40: 정기 메일을 보내지 못했습니다. (MailSendException ← UnprocessableContent)""";
            case MAIL_QUOTA_EXCEEDED -> """
                Resend의 하루 발송 한도를 넘어 남은 발송을 멈췄습니다. 보냄 98통, 한도 때문에 못 보냄 40통. 다른 이유로 실패 2통.

                구독자 12, 15: 정기 메일을 보내지 못했습니다. (MailSendException ← ResourceAccessException)
                못 보낸 메일은 다시 보내지 않고, 다음 날은 평소대로 시도합니다. Resend 요금제를 확인해 주세요.""";
            case AI_COST_LIMIT -> "오늘 AI 비용이 $5.02로 한도($5)를 넘었어요. 남은 레포 3개는 짧은 소개로 바꿨어요.";
            case ALL_SHORT -> "오늘 소개 10개가 모두 짧은 소개입니다. 메일은 그대로 보냅니다." + " Anthropic API 키·GitHub 토큰·AI 비용 한도를 확인해 주세요.";
            case STEP_FAILED ->
                "FETCHING_DETAIL 단계가 실패했습니다 (IllegalStateException)."
                        + " 상태를 그대로 두고 다음 tick에서 다시 시도합니다. 08:05까지 발송을 시작하지 못하면 발송 놓침 알림이 갑니다.";
            case REPO_INFO_FAILED -> "레포 정보를 하나도 받지 못했습니다. 대상 120개. 첫 실패 이유: RepoInfoClientException";
            case DEPLOY_DONE -> "Resend: 정상 (메시지 ID 4ef9a417-02e9-4d39-ad75-9611e0fcc33c)\n디스코드: 정상";
            case RESEND_CHECK_FAILED ->
                "05:00 배치 시작 때 Resend 연결 확인이 실패했습니다: Resend 발송 요청이 실패했습니다: HTTP 403 validation_error\n\n"
                        + "수집·분석은 그대로 하고 08:00 발송도 그대로 시도합니다. RESEND_API_KEY와 보내는 도메인 인증을 확인해 주세요.";
            case DISCORD_CHECK_FAILED ->
                "05:00 배치 시작 때 디스코드 웹훅 확인이 실패했습니다: HTTP 404\n\n"
                        + "이 문제가 풀릴 때까지 운영자 알림이 디스코드로 오지 않습니다."
                        + " 웹훅이 지워졌으면 새 웹훅 주소를 DISCORD_WEBHOOK_URL에 넣고 운영 앱을 다시 띄워 주세요.";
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
