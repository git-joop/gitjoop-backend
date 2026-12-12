package com.gitjoop.mail.alert;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FileOperatorAlertSender implements OperatorAlertPort {

    private static final Logger log = LoggerFactory.getLogger(FileOperatorAlertSender.class);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final Path directory;
    private final Clock clock;
    private final String siteName;
    private final AtomicLong sequence = new AtomicLong();

    public FileOperatorAlertSender(Path directory, Clock clock, String siteName) {
        this.directory = directory;
        this.clock = clock;
        this.siteName = siteName;
    }

    @Override
    public void sendAlert(AlertType type, LocalDate date, String message) {
        String id = STAMP.format(LocalDateTime.ofInstant(clock.instant(), CoreConfiguration.ZONE)) + "-"
                + sequence.incrementAndGet();
        Path file = directory.resolve(id + ".alert.txt");
        try {
            Files.createDirectories(directory);
            Files.writeString(file, OperatorAlertContent.of(siteName, type, date, message), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            throw new OperatorAlertException(
                    "운영자 알림 파일을 저장하지 못했습니다: " + file.toAbsolutePath() + " (" + LogSafe.describe(e) + ")");
        }
        log.info("운영자 알림을 파일로 저장했습니다: {}", file.toAbsolutePath());
    }

    @Override
    public void checkConnection() {}

    Path directory() {
        return directory;
    }
}
