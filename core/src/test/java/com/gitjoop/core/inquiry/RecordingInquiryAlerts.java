package com.gitjoop.core.inquiry;

import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** 새 문의 알림을 기록하는 가짜 포트. {@code failure}가 있으면 기록한 뒤 던진다. */
public class RecordingInquiryAlerts implements OperatorAlertPort {

    public record Alert(AlertType type, LocalDate date, String message) {}

    final List<Alert> sent = new CopyOnWriteArrayList<>();
    volatile RuntimeException failure;

    void reset() {
        sent.clear();
        failure = null;
    }

    @Override
    public void sendAlert(AlertType type, LocalDate date, String message) {
        sent.add(new Alert(type, date, message));
        if (failure != null) {
            throw failure;
        }
    }

    @Override
    public void checkConnection() {}
}
