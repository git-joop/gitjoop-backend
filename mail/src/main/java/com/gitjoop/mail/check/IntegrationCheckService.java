package com.gitjoop.mail.check;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.mail.alert.OperatorAlertContent;
import com.gitjoop.mail.alert.OperatorAlertException;
import com.gitjoop.mail.send.MailSendException;
import com.gitjoop.mail.send.MailSender;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class IntegrationCheckService {

    static final String DEPLOY_TEST_ADDRESS = "delivered+deploy@resend.dev";
    static final String BATCH_TEST_ADDRESS = "delivered+batch@resend.dev";
    static final String ON_DEPLOY = "운영 배포 직후";
    static final String ON_BATCH = "05:00 배치 시작 때";

    private static final Logger log = LoggerFactory.getLogger(IntegrationCheckService.class);

    private final MailSender mailSender;
    private final OperatorAlertPort alerts;
    private final Clock clock;
    private final String siteName;
    private final String fromAddress;
    private final String operatorAddress;

    public IntegrationCheckService(
            MailSender mailSender,
            OperatorAlertPort alerts,
            Clock clock,
            String siteName,
            String fromAddress,
            String operatorAddress) {
        this.mailSender = mailSender;
        this.alerts = alerts;
        this.clock = clock;
        this.siteName = siteName;
        this.fromAddress = fromAddress;
        this.operatorAddress = operatorAddress;
    }

    public void checkOnStartup() {
        try {
            LocalDate today = today();
            ResendResult resend = checkResend(DEPLOY_TEST_ADDRESS);
            String deployMessage =
                    (resend.ok() ? "Resend: 정상 (메시지 ID " + resend.detail() + ")" : "Resend: 실패 — " + resend.detail())
                            + "\n디스코드: 정상";
            String discordFailure = null;
            try {
                alerts.sendAlert(AlertType.DEPLOY_DONE, today, deployMessage);
                log.info("앱 시작 외부 연동 확인: 디스코드 정상");
            } catch (RuntimeException e) {
                discordFailure = discordReason(e);
                log.warn("앱 시작 외부 연동 확인: 디스코드 실패 ({})", discordFailure);
            }
            if (discordFailure == null) {
                return;
            }
            if (resend.ok()) {
                sendDiscordFailureMail(today, ON_DEPLOY, discordFailure);
            } else {
                log.error("앱 시작 외부 연동 확인: Resend와 디스코드가 모두 실패해 알리지 못했습니다");
            }
        } catch (RuntimeException e) {
            log.error("앱 시작 외부 연동 확인 중 예상하지 못한 오류 ({})", LogSafe.describe(e));
        }
    }

    public void checkOnBatchStart(LocalDate runDate) {
        try {
            LocalDate today = today();
            ResendResult resend = checkResend(BATCH_TEST_ADDRESS);
            String discordFailure = null;
            try {
                alerts.checkConnection();
                log.info("배치 시작 외부 연동 확인 {}: 디스코드 정상", runDate);
            } catch (RuntimeException e) {
                discordFailure = discordReason(e);
                log.warn("배치 시작 외부 연동 확인 {}: 디스코드 실패 ({})", runDate, discordFailure);
            }
            if (resend.ok() && discordFailure == null) {
                return;
            }
            if (!resend.ok() && discordFailure != null) {
                log.error("배치 시작 외부 연동 확인 {}: Resend와 디스코드가 모두 실패해 알리지 못했습니다", runDate);
            } else if (!resend.ok()) {
                sendResendFailureAlert(today, resend.detail());
            } else {
                sendDiscordFailureMail(today, ON_BATCH, discordFailure);
            }
        } catch (RuntimeException e) {
            log.error("배치 시작 외부 연동 확인 중 예상하지 못한 오류 ({})", LogSafe.describe(e));
        }
    }

    private ResendResult checkResend(String testAddress) {
        OutgoingMail mail = new OutgoingMail(
                fromAddress,
                testAddress,
                "[" + siteName + " 운영] Resend 연결 확인",
                null,
                siteName + " Resend 연결 확인 메일입니다.",
                Map.of());
        try {
            String messageId = mailSender.send(mail).messageId();
            log.info("외부 연동 확인: Resend 정상 (메시지 ID {})", messageId);
            return new ResendResult(true, messageId);
        } catch (RuntimeException e) {
            String reason = resendReason(e);
            log.warn("외부 연동 확인: Resend 실패 ({})", reason);
            return new ResendResult(false, reason);
        }
    }

    private void sendResendFailureAlert(LocalDate today, String reason) {
        String message = ON_BATCH + " Resend 연결 확인이 실패했습니다: " + reason
                + "\n\n수집·분석은 그대로 하고 08:00 발송도 그대로 시도합니다. RESEND_API_KEY와 보내는 도메인 인증을 확인해 주세요.";
        try {
            alerts.sendAlert(AlertType.RESEND_CHECK_FAILED, today, message);
        } catch (RuntimeException e) {
            log.error("Resend 연결 확인 실패 알림을 보내지 못했습니다 ({})", discordReason(e));
        }
    }

    private void sendDiscordFailureMail(LocalDate today, String when, String reason) {
        String message = when + " 디스코드 웹훅 확인이 실패했습니다: " + reason
                + "\n\n이 문제가 풀릴 때까지 운영자 알림이 디스코드로 오지 않습니다."
                + " 웹훅이 지워졌으면 새 웹훅 주소를 DISCORD_WEBHOOK_URL에 넣고 운영 앱을 다시 띄워 주세요.";
        String content = OperatorAlertContent.of(siteName, AlertType.DISCORD_CHECK_FAILED, today, message);
        String subject = content.lines().findFirst().orElse("");
        try {
            mailSender.send(new OutgoingMail(fromAddress, operatorAddress, subject, null, content, Map.of()));
            log.info("디스코드 연결 확인 실패를 운영자 메일로 알렸습니다");
        } catch (RuntimeException e) {
            log.error("디스코드 연결 확인 실패 운영자 메일을 보내지 못했습니다 ({})", resendReason(e));
        }
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
    }

    private static String resendReason(RuntimeException e) {
        if (e instanceof MailSendException && e.getMessage() != null) {
            return e.getMessage();
        }
        return LogSafe.describe(e);
    }

    private static String discordReason(RuntimeException e) {
        if (e instanceof OperatorAlertException alert && alert.reason() != null) {
            return alert.reason();
        }
        return LogSafe.describe(e);
    }

    private record ResendResult(boolean ok, String detail) {}
}
