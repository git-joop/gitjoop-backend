package com.gitjoop.mail.send;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.port.MailDeliveryException;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.core.view.OperatorAlertView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.RenderedMail;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

/**
 * 운영자 알림 (02-architecture.md §2.4). 설정의 운영자 주소 1개로, 설정의 보내는 주소에서 보낸다.
 * 제목 {@code [{site.name} 운영] {AlertType.label()} {M/D}}. 하루 1통 제한은 부르는 쪽이 지킨다.
 *
 * <p>렌더링·발송 중 나는 모든 {@link RuntimeException}은 {@link MailDeliveryException}으로 감싸 던진다
 * (02-architecture.md §5 메일 포트의 예외 계약).
 */
@Component
public class OperatorAlertMailSender implements OperatorAlertPort {

    private final MailContentRenderer contents;
    private final MailSender sender;
    private final GitjoopProperties properties;

    public OperatorAlertMailSender(MailContentRenderer contents, MailSender sender, GitjoopProperties properties) {
        this.contents = contents;
        this.sender = sender;
        this.properties = properties;
    }

    @Override
    public void sendAlert(AlertType type, LocalDate date, String message) {
        try {
            RenderedMail rendered = contents.operatorAlert(new OperatorAlertView(type, type.label(), date, message));
            sender.send(new OutgoingMail(properties.mail().fromAddress(), properties.mail().operatorAddress(),
                    rendered.subject(), rendered.html(), rendered.text(), null));
        } catch (MailDeliveryException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new MailDeliveryException("운영자 알림을 보내지 못했습니다: " + type, e);
        }
    }
}
