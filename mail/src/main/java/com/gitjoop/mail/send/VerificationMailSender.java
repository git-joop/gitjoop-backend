package com.gitjoop.mail.send;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.port.MailDeliveryException;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.RenderedMail;
import org.springframework.stereotype.Component;

/**
 * 인증 메일 (F-003). 보내는 주소는 설정의 보내는 주소, 받는 주소는 신청한 주소.
 * 인증 주소({@code {base}/subscribe/verify?token=…})는 부르는 쪽(구독 도메인)이 만들어 넘기고, 그대로 템플릿에 넣는다.
 */
@Component
public class VerificationMailSender implements VerificationMailPort {

    private final MailContentRenderer contents;
    private final MailSender sender;
    private final GitjoopProperties properties;

    public VerificationMailSender(MailContentRenderer contents, MailSender sender, GitjoopProperties properties) {
        this.contents = contents;
        this.sender = sender;
        this.properties = properties;
    }

    @Override
    public void sendVerificationMail(String email, String verifyUrl) {
        RenderedMail rendered = contents.verification(verifyUrl);
        OutgoingMail mail = new OutgoingMail(properties.mail().fromAddress(), email, rendered.subject(),
                rendered.html(), rendered.text(), null);
        try {
            sender.send(mail);
        } catch (MailSendException e) {
            throw new MailDeliveryException("인증 메일을 보내지 못했습니다.", e);
        }
    }
}
