package com.gitjoop.batch.schedule;

import com.gitjoop.batch.schedule.DailyRunTransitions.SendFinish;
import com.gitjoop.core.delivery.DeliveryFailure;
import java.util.List;

public record SendReport(SendFinish finish, long sent, long sending, long pending, List<DeliveryFailure> failures) {

    static final SendReport NOT_SENDING = new SendReport(SendFinish.NOT_SENDING, 0, 0, 0, List.of());

    public SendReport {
        failures = List.copyOf(failures);
    }
}
