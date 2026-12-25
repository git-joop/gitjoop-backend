package com.gitjoop.acceptance.support;

import com.gitjoop.core.delivery.SendQuota;
import com.gitjoop.mail.send.MailQuotaExceededException;
import com.gitjoop.mail.send.MailSendException;
import com.gitjoop.mail.send.MailSendResult;
import com.gitjoop.mail.send.MailSender;
import com.gitjoop.mail.send.OutgoingMail;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;

/**
 * 보낸 메일을 모으는 가짜 {@link MailSender}. 실제로 보내지 않는다.
 * 메시지 ID는 {@code fake-1}, {@code fake-2} … 순서이다 (반송 웹훅 연결 테스트용).
 * {@link #failFor}에 넣은 주소로 보내면 {@link MailSendException}을 던지고, 그 메일은 {@link #sent()}에 넣지 않는다.
 * {@link #failFor(String, String)}는 예외 메시지를 정한다 (Resend 오류 응답 흉내, TE-016).
 * {@link #exceedQuotaFrom}은 그 주소로 보낼 때부터 {@link #restoreQuota()}까지 모든 메일을 한도 초과로 거절한다 (TE-033).
 */
public class RecordingMailSender implements MailSender {

    /** 보낸 메일과 돌려준 메시지 ID. */
    public record SentMail(OutgoingMail mail, String messageId) {}

    private final List<SentMail> sent = new CopyOnWriteArrayList<>();
    private final List<OutgoingMail> attempts = new CopyOnWriteArrayList<>();
    private final Map<String, String> failingRecipients = new ConcurrentHashMap<>();
    private final AtomicInteger sequence = new AtomicInteger();
    private volatile @Nullable String quotaStartsAt;
    private volatile @Nullable SendQuota quota;
    private volatile boolean quotaExceeded;

    public void reset() {
        sent.clear();
        attempts.clear();
        failingRecipients.clear();
        sequence.set(0);
        restoreQuota();
    }

    /** 이 주소로 보내는 메일부터 누구에게 보내든 {@link MailQuotaExceededException}으로 거절한다. */
    public void exceedQuotaFrom(String recipient, SendQuota exceeded) {
        quotaStartsAt = recipient;
        quota = exceeded;
        quotaExceeded = false;
    }

    /** 한도가 다시 찼다. 이후 메일은 평소대로 보낸다. */
    public void restoreQuota() {
        quotaStartsAt = null;
        quota = null;
        quotaExceeded = false;
    }

    /** 이 주소로 보내면 실패한다. */
    public void failFor(String recipient) {
        failFor(recipient, "가짜 메일 발송 실패 (acceptance): " + recipient);
    }

    /** 이 주소로 보내면 {@code message}를 담은 {@link MailSendException}으로 실패한다. */
    public void failFor(String recipient, String message) {
        failingRecipients.put(recipient, message);
    }

    /** 보내기에 성공한 메일 (보낸 순서). */
    public List<SentMail> sent() {
        return List.copyOf(sent);
    }

    /** 실패 포함 보내려고 한 메일. */
    public List<OutgoingMail> attempts() {
        return List.copyOf(attempts);
    }

    public List<SentMail> sentTo(String recipient) {
        return sent.stream().filter(m -> m.mail().to().equals(recipient)).toList();
    }

    @Override
    public MailSendResult send(OutgoingMail mail) {
        attempts.add(mail);
        if (mail.to().equals(quotaStartsAt)) {
            quotaExceeded = true;
        }
        SendQuota exceeded = quota;
        if (quotaExceeded && exceeded != null) {
            throw new MailQuotaExceededException(
                    "가짜 메일 한도 초과 (acceptance): " + mail.to(), exceeded, new IllegalStateException("429"));
        }
        String failure = failingRecipients.get(mail.to());
        if (failure != null) {
            throw new MailSendException(failure);
        }
        String messageId = "fake-" + sequence.incrementAndGet();
        sent.add(new SentMail(mail, messageId));
        return new MailSendResult(messageId);
    }
}
