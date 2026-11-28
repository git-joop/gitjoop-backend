package com.gitjoop.acceptance.support;

import com.gitjoop.mail.send.MailSendException;
import com.gitjoop.mail.send.MailSendResult;
import com.gitjoop.mail.send.MailSender;
import com.gitjoop.mail.send.OutgoingMail;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 보낸 메일을 모으는 가짜 {@link MailSender}. 실제로 보내지 않는다.
 * 메시지 ID는 {@code fake-1}, {@code fake-2} … 순서이다 (반송 웹훅 연결 테스트용).
 * {@link #failFor}에 넣은 주소로 보내면 {@link MailSendException}을 던지고, 그 메일은 {@link #sent()}에 넣지 않는다.
 */
public class RecordingMailSender implements MailSender {

    /** 보낸 메일과 돌려준 메시지 ID. */
    public record SentMail(OutgoingMail mail, String messageId) {}

    private final List<SentMail> sent = new CopyOnWriteArrayList<>();
    private final List<OutgoingMail> attempts = new CopyOnWriteArrayList<>();
    private final Set<String> failingRecipients = ConcurrentHashMap.newKeySet();
    private final AtomicInteger sequence = new AtomicInteger();

    public void reset() {
        sent.clear();
        attempts.clear();
        failingRecipients.clear();
        sequence.set(0);
    }

    /** 이 주소로 보내면 실패한다. */
    public void failFor(String recipient) {
        failingRecipients.add(recipient);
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
        if (failingRecipients.contains(mail.to())) {
            throw new MailSendException("가짜 메일 발송 실패 (acceptance): " + mail.to());
        }
        String messageId = "fake-" + sequence.incrementAndGet();
        sent.add(new SentMail(mail, messageId));
        return new MailSendResult(messageId);
    }
}
