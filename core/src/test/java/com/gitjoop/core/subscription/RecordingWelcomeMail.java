package com.gitjoop.core.subscription;

import com.gitjoop.core.port.WelcomeMailPort;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** 환영 메일 포트 호출을 기록만 하는 가짜. {@code failure}를 정하면 기록하지 않고 그 예외를 던진다. */
class RecordingWelcomeMail implements WelcomeMailPort {

    record Sent(String email, String unsubscribeToken, LocalDate digestDate, String thread) {}

    final List<Sent> sent = new CopyOnWriteArrayList<>();
    volatile RuntimeException failure;

    @Override
    public void sendWelcomeMail(String email, String unsubscribeToken, LocalDate digestDate) {
        if (failure != null) {
            throw failure;
        }
        sent.add(new Sent(
                email, unsubscribeToken, digestDate, Thread.currentThread().getName()));
    }

    void reset() {
        sent.clear();
        failure = null;
    }
}
