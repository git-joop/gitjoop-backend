package com.gitjoop.core.port;

import com.gitjoop.core.view.AlertType;
import java.time.LocalDate;

public interface OperatorAlertPort {

    void sendAlert(AlertType type, LocalDate date, String message) throws RuntimeException;
}
