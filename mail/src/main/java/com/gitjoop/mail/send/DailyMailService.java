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

/**
 * 정기 메일 1통을 조립해 보낸다 (F-007, F-009, F-031). 발송 루프와 발송 기록은 부르는 쪽(BE-013)이 맡는다.
 *
 * <ul>
 *   <li>본문 수신 거부 링크: {@code {base}/unsubscribe?token={수신 거부 토큰}}</li>
 *   <li>{@code List-Unsubscribe: <{base}/unsubscribe/one-click?token={수신 거부 토큰}>}</li>
 *   <li>{@code List-Unsubscribe-Post: List-Unsubscribe=One-Click}</li>
 * </ul>
 * 미리보기 메일은 운영자 주소로 가고, 수신 거부 링크·헤더에 어떤 구독자 토큰과도 같지 않은 토큰을 넣는다
 * (02-architecture.md §5.1).
 */
@Service
public class DailyMailService {

    public static final String LIST_UNSUBSCRIBE = "List-Unsubscribe";
    public static final String LIST_UNSUBSCRIBE_POST = "List-Unsubscribe-Post";
    public static final String ONE_CLICK = "List-Unsubscribe=One-Click";
    /** 미리보기 토큰 머리. 구독자 토큰과 섞이지 않게 하고, 로그·파일에서 알아보기 쉽게 한다. */
    static final String PREVIEW_TOKEN_PREFIX = "preview-";

    private static final int MAX_TOKEN_ATTEMPTS = 10;
    /** 정기 메일 실패의 고정 문구. 발송 행 실패 사유(02-architecture.md §2.4)의 앞부분. */
    public static final String DAILY_FAILURE = "정기 메일을 보내지 못했습니다.";
    /** 미리보기 메일 실패의 고정 문구. */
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

    /**
     * 구독자 1명에게 보낸다.
     *
     * @throws MailSendException 렌더링·발송 중 어떤 {@link RuntimeException}이 나도 이것으로 감싼다.
     *         다시 보내지 않는다 (F-006, 01-backend-setup.md §5.2 정기 메일 API의 실패 계약).
     *         요청 수 초과면 {@link MailRateLimitedException}을 감싸지 않고 그대로 던진다(다시 보낼지는 부르는 쪽).
     */
    public MailSendResult sendToSubscriber(DigestView digest, String email, String unsubscribeToken) {
        return wrapFailures(() -> sender.send(composeForSubscriber(digest, email, unsubscribeToken)), DAILY_FAILURE);
    }

    /**
     * 미리보기 메일을 운영자 주소 1개로 보낸다 (F-007).
     *
     * @throws MailSendException 렌더링·미리보기 토큰 생성·조회·발송 중 어떤 {@link RuntimeException}이 나도
     *         이것으로 감싼다 (01-backend-setup.md §5.2 정기 메일 API의 실패 계약).
     *         요청 수 초과면 {@link MailRateLimitedException}을 그대로 던진다.
     */
    public MailSendResult sendPreview(DigestView digest) {
        return wrapFailures(() -> sender.send(composePreview(digest)), PREVIEW_FAILURE);
    }

    /**
     * 이미 {@link MailSendException}이면(하위 타입 {@link MailRateLimitedException} 포함) 그대로,
     * 다른 {@link RuntimeException}은 감싸 던진다.
     */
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

    /** 어떤 구독자의 수신 거부 토큰과도 같지 않은 토큰. 눌러도 수신 거부 완료 화면만 나온다. */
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
