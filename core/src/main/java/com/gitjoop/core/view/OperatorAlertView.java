package com.gitjoop.core.view;

import java.time.LocalDate;

public record OperatorAlertView(AlertType type, String typeLabel, LocalDate date, String message) {}
