package com.gitjoop.core.port;

import java.time.LocalDate;

public interface OperatorAlertPort {

    void sendAlert(AlertType type, LocalDate date, String message) throws RuntimeException;

    void checkConnection() throws RuntimeException;
}
