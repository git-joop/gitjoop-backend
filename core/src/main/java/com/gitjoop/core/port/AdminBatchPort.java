package com.gitjoop.core.port;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

public interface AdminBatchPort {

    BatchStartResult startDailyBatch(LocalDate date);

    Set<LocalDate> runningDates();

    ReanalyzeResult reanalyze(LocalDate date, String fullName);

    PreviewResendResult resendPreview(LocalDate date);

    Optional<AdminPrompt> analysisInput(LocalDate date, String fullName);
}
