package com.gitjoop.batch.schedule;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.run.DailyRunStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local")
public class LocalBatchCommand implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LocalBatchCommand.class);

    public static final String OPTION = "run-daily-batch";

    private final DailyBatchRunner runner;
    private final Clock clock;

    public LocalBatchCommand(DailyBatchRunner runner, Clock clock) {
        this.runner = runner;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!args.containsOption(OPTION)) {
            return;
        }
        for (LocalDate date : dates(args.getOptionValues(OPTION))) {
            run(date);
        }
    }

    public @Nullable DailyRunStatus run(LocalDate date) {
        log.info("관리용 명령: {} 하루 배치 실행", date);
        DailyRunStatus status = runner.runDay(date);
        log.info("관리용 명령: {} 끝, 상태 {}", date, status);
        return status;
    }

    List<LocalDate> dates(@Nullable List<String> values) {
        List<LocalDate> dates = new ArrayList<>();
        for (String value : values == null ? List.<String>of() : values) {
            for (String part : value.split(",", -1)) {
                if (!part.isBlank()) {
                    dates.add(LocalDate.parse(part.strip()));
                }
            }
        }
        if (dates.isEmpty()) {
            dates.add(LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE));
        }
        return dates;
    }
}
