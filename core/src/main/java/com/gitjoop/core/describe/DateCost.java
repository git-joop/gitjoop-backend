package com.gitjoop.core.describe;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DateCost(LocalDate date, BigDecimal costUsd) {}
