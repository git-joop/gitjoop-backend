package com.gitjoop.batch.send;

import com.gitjoop.core.view.DigestView;
import com.gitjoop.mail.send.DailyMailService;
import com.gitjoop.mail.send.MailSendResult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * 가짜 정기 메일 서비스. 보낸 받는 사람을 순서대로 기록하고, 보내기 직전에 테스트 동작(예외, 수신 거부, 인증)을 끼운다.
 * 운영자 미리보기는 {@link #OPERATOR}로 기록한다.
 */
class FakeDailyMailService extends DailyMailService {

    static final String OPERATOR = "(operator)";

    private final List<String> sent = Collections.synchronizedList(new ArrayList<>());
    /** 성공·실패와 상관없이 메일 서비스를 부른 받는 사람(429 재시도 포함). */
    private final List<String> attempts = Collections.synchronizedList(new ArrayList<>());

    private volatile Consumer<String> beforeSend = to -> {};

    FakeDailyMailService() {
        super(null, null, null, null);
    }

    @Override
    public MailSendResult sendToSubscriber(DigestView digest, String email, String unsubscribeToken) {
        return send(email);
    }

    @Override
    public MailSendResult sendPreview(DigestView digest) {
        return send(OPERATOR);
    }

    private MailSendResult send(String to) {
        attempts.add(to);
        beforeSend.accept(to);
        sent.add(to);
        return new MailSendResult("msg-" + sent.size());
    }

    List<String> sent() {
        return List.copyOf(sent);
    }

    List<String> attempts() {
        return List.copyOf(attempts);
    }

    void beforeSend(Consumer<String> action) {
        this.beforeSend = action;
    }

    void reset() {
        sent.clear();
        attempts.clear();
        beforeSend = to -> {};
    }
}
