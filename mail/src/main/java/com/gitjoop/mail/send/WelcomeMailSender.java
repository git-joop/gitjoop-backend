package com.gitjoop.mail.send;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.port.MailDeliveryException;
import com.gitjoop.core.port.WelcomeMailPort;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.archive.ArchiveQueryService;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.RenderedMail;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class WelcomeMailSender implements WelcomeMailPort {

    private final ArchiveQueryService archive;
    private final MailContentRenderer contents;
    private final MailSender sender;
    private final GitjoopProperties properties;

    public WelcomeMailSender(
            ArchiveQueryService archive,
            MailContentRenderer contents,
            MailSender sender,
            GitjoopProperties properties) {
        this.archive = archive;
        this.contents = contents;
        this.sender = sender;
        this.properties = properties;
    }

    @Override
    public void sendWelcomeMail(String email, String unsubscribeToken, @Nullable LocalDate digestDate) {
        try {
            DigestView digest =
                    digestDate == null ? null : archive.digest(digestDate).orElse(null);
            UnsubscribeLinks links = UnsubscribeLinks.of(properties.publicBaseUrl(), unsubscribeToken);
            RenderedMail rendered =
                    contents.welcome(digest, links.pageUrl(), properties.mail().previewMode());
            sender.send(new OutgoingMail(
                    properties.mail().fromAddress(),
                    email,
                    rendered.subject(),
                    rendered.html(),
                    rendered.text(),
                    links.headers()));
        } catch (MailDeliveryException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new MailDeliveryException("환영 메일을 보내지 못했습니다.", e);
        }
    }
}
