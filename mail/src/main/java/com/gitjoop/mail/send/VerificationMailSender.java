package com.gitjoop.mail.send;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.port.MailDeliveryException;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.RenderedMail;
import java.util.Map;
import org.springframework.stereotype.Component;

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
        try {
            RenderedMail rendered = contents.verification(verifyUrl);
            sender.send(new OutgoingMail(
                    properties.mail().fromAddress(),
                    email,
                    rendered.subject(),
                    rendered.html(),
                    rendered.text(),
                    Map.of()));
        } catch (MailDeliveryException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new MailDeliveryException("인증 메일을 보내지 못했습니다.", e);
        }
    }
}
