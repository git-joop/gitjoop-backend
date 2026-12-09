package com.gitjoop.mail.alert;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.view.AlertType;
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

/**
 * local 프로필용 운영자 알림 (01-backend-setup.md §5.4, BE-031). 디스코드를 부르지 않고 디스코드에 보낼 것과 같은 {@code content}를
 * {@code {outbox-dir}/{id}.alert.txt}로 저장한다. {@code {id}}는 파일 {@code MailSender}와 같은 형식
 * ({@code yyyyMMdd-HHmmss-SSS-순번}).
 */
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

    Path directory() {
        return directory;
    }
}
