package com.gitjoop.batch.schedule;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.run.DailyRunStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * local 관리용 명령 (01-backend-setup.md §7): 시각과 상관없이 하루 배치를 한 번에 돈다.
 *
 * <pre>
 * ./gradlew :app:bootRun --args='--spring.profiles.active=local --run-daily-batch'
 * ./gradlew :app:bootRun --args='--spring.profiles.active=local --run-daily-batch=2026-11-27,2026-11-28'
 * </pre>
 *
 * 값이 없으면 오늘(KST), 날짜를 쉼표로 여러 개 주면 그 순서대로 돈다(순위 변화를 보려면 연속한 날짜 2개). 끝나도 앱은 계속 떠 있어
 * 웹 화면·{@code var/mail}의 메일 파일로 결과를 본다. 외부 연동은 local 가짜 빈을 쓰고, 07:50 마감은 꺼져 있다
 * ({@code application-local.yml}의 {@code gitjoop.analyze.deadline-enabled: false}). local은 스케줄러도 꺼져 있어
 * ({@code gitjoop.schedule.enabled: false}) 배치는 이 명령으로만 돈다(gitjoop-docs#60).
 */
@Component
@Profile("local")
public class LocalBatchCommand implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LocalBatchCommand.class);

    /** 명령줄 옵션 이름: {@code --run-daily-batch[=yyyy-MM-dd[,yyyy-MM-dd...]]}. */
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

    /** 그 날짜의 {@code daily_run}으로 하루 배치를 끝까지 돈다. */
    public DailyRunStatus run(LocalDate date) {
        log.info("관리용 명령: {} 하루 배치 실행", date);
        DailyRunStatus status = runner.runDay(date);
        log.info("관리용 명령: {} 끝, 상태 {}", date, status);
        return status;
    }

    List<LocalDate> dates(List<String> values) {
        List<LocalDate> dates = new ArrayList<>();
        for (String value : values == null ? List.<String>of() : values) {
            for (String part : value.split(",")) {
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
