package com.gitjoop.mail.send;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.RenderedMail;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DailyMailService {

    public static final String LIST_UNSUBSCRIBE = "List-Unsubscribe";
    public static final String LIST_UNSUBSCRIBE_POST = "List-Unsubscribe-Post";
    public static final String ONE_CLICK = "List-Unsubscribe=One-Click";
    static final String PREVIEW_TOKEN_PREFIX = "preview-";

    private static final int MAX_TOKEN_ATTEMPTS = 10;
    public static final String DAILY_FAILURE = "정기 메일을 보내지 못했습니다.";
    public static final String PREVIEW_FAILURE = "미리보기 메일을 보내지 못했습니다.";

    private final MailContentRenderer contents;
    private final MailSender sender;
    private final GitjoopProperties properties;
    private final SubscriberRepository subscribers;
    private final Supplier<String> previewTokenGenerator;

    @Autowired
    public DailyMailService(
            MailContentRenderer contents,
            MailSender sender,
            GitjoopProperties properties,
            SubscriberRepository subscribers) {
        this(contents, sender, properties, subscribers, DailyMailService::randomPreviewToken);
    }

    DailyMailService(
            MailContentRenderer contents,
            MailSender sender,
            GitjoopProperties properties,
            SubscriberRepository subscribers,
            Supplier<String> previewTokenGenerator) {
        this.contents = contents;
        this.sender = sender;
        this.properties = properties;
        this.subscribers = subscribers;
        this.previewTokenGenerator = previewTokenGenerator;
    }

    public MailSendResult sendToSubscriber(DigestView digest, String email, String unsubscribeToken) {
        return wrapFailures(() -> sender.send(composeForSubscriber(digest, email, unsubscribeToken)), DAILY_FAILURE);
    }

    public MailSendResult sendPreview(DigestView digest) {
        return wrapFailures(() -> sender.send(composePreview(digest)), PREVIEW_FAILURE);
    }

    private static MailSendResult wrapFailures(Supplier<MailSendResult> send, String message) {
        try {
            return send.get();
        } catch (MailSendException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new MailSendException(message, e);
        }
    }

    public OutgoingMail composeForSubscriber(DigestView digest, String email, String unsubscribeToken) {
        return compose(digest, email, unsubscribeToken);
    }

    public OutgoingMail composePreview(DigestView digest) {
        return compose(digest, properties.mail().operatorAddress(), previewUnsubscribeToken());
    }

    private OutgoingMail compose(DigestView digest, String to, String unsubscribeToken) {
        String token = URLEncoder.encode(unsubscribeToken, StandardCharsets.UTF_8);
        String base = properties.publicBaseUrl();
        RenderedMail rendered = contents.daily(digest, base + "/unsubscribe?token=" + token);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(LIST_UNSUBSCRIBE, "<" + base + "/unsubscribe/one-click?token=" + token + ">");
        headers.put(LIST_UNSUBSCRIBE_POST, ONE_CLICK);
        return new OutgoingMail(
                properties.mail().fromAddress(), to, rendered.subject(), rendered.html(), rendered.text(), headers);
    }

    String previewUnsubscribeToken() {
        for (int i = 0; i < MAX_TOKEN_ATTEMPTS; i++) {
            String token = previewTokenGenerator.get();
            if (subscribers.findByUnsubscribeToken(token).isEmpty()) {
                return token;
            }
        }
        throw new IllegalStateException("구독자 토큰과 겹치지 않는 미리보기 토큰을 만들지 못했습니다.");
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    static String randomPreviewToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return PREVIEW_TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
