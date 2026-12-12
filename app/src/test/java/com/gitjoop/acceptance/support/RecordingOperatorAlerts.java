package com.gitjoop.acceptance.support;

import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.mail.alert.OperatorAlertContent;
import com.gitjoop.mail.alert.OperatorAlertException;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 운영자 알림을 기록하는 가짜 {@link OperatorAlertPort} (BE-031). 디스코드를 부르지 않는다.
 * 기록에는 디스코드로 보냈을 {@code content}({@link OperatorAlertContent})도 함께 둔다.
 * {@link #failAll()}이면 기록한 뒤 {@link OperatorAlertException}을 던진다.
 */
public class RecordingOperatorAlerts implements OperatorAlertPort {

    /** 보내려고 한 알림. {@link #content()}는 디스코드 {@code content}와 같다. */
    public record Alert(AlertType type, LocalDate date, String message, String content) {

        /** {@code [깃줍 운영] 수집 실패 11/25} 형식의 첫 줄. */
        public String firstLine() {
            return content.lines().findFirst().orElse("");
        }
    }

    private final String siteName;
    private final List<Alert> sent = new CopyOnWriteArrayList<>();
    private volatile boolean failing;
    private final AtomicInteger connectionChecks = new AtomicInteger();

    public RecordingOperatorAlerts(String siteName) {
        this.siteName = siteName;
    }

    public void reset() {
        sent.clear();
        failing = false;
        connectionChecks.set(0);
    }

    /** 이후 알림은 기록만 하고 보내기에 실패한다. 연결 확인({@link #checkConnection()})도 실패한다. */
    public void failAll() {
        failing = true;
    }

    /** 보내려고 한 알림 (실패 포함, 순서대로). */
    public List<Alert> sent() {
        return List.copyOf(sent);
    }

    public List<Alert> ofType(AlertType type) {
        return sent.stream().filter(a -> a.type() == type).toList();
    }

    @Override
    public void sendAlert(AlertType type, LocalDate date, String message) {
        sent.add(new Alert(type, date, message, OperatorAlertContent.of(siteName, type, date, message)));
        if (failing) {
            throw new OperatorAlertException("가짜 운영자 알림 실패 (acceptance)");
        }
    }

    /** {@link #checkConnection()}을 부른 횟수 (실패 포함, BE-061). */
    public int connectionChecks() {
        return connectionChecks.get();
    }

    @Override
    public void checkConnection() {
        connectionChecks.incrementAndGet();
        if (failing) {
            throw new OperatorAlertException("가짜 운영자 알림 연결 확인 실패 (acceptance)");
        }
    }
}
