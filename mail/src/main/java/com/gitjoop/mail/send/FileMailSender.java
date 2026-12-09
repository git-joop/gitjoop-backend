package com.gitjoop.mail.send;

import com.gitjoop.core.config.CoreConfiguration;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * local 프로필용: 실제로 보내지 않고 메일을 파일로 저장한다 (01-backend-setup.md §8).
 * 한 통마다 {@code {id}.html}(HTML이 있을 때), {@code {id}.txt}, {@code {id}.meta.txt}(보내는 사람·받는 사람·제목·헤더)를 쓴다.
 * 돌려주는 메시지 ID는 {@code {id}}이다.
 */
public class FileMailSender implements MailSender {

    private static final Logger log = LoggerFactory.getLogger(FileMailSender.class);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final Path directory;
    private final Clock clock;
    private final AtomicLong sequence = new AtomicLong();

    public FileMailSender(Path directory, Clock clock) {
        this.directory = directory;
        this.clock = clock;
    }

    @Override
    public MailSendResult send(OutgoingMail mail) {
        String id = STAMP.format(LocalDateTime.ofInstant(clock.instant(), CoreConfiguration.ZONE)) + "-"
                + sequence.incrementAndGet();
        try {
            Files.createDirectories(directory);
            if (mail.html() != null) {
                write(id + ".html", mail.html());
            }
            write(id + ".txt", mail.text());
            write(id + ".meta.txt", meta(mail));
        } catch (IOException | UncheckedIOException e) {
            throw new MailSendException("메일 파일을 저장하지 못했습니다: " + directory, e);
        }
        // 로그에는 이메일 주소를 남기지 않는다 (02-architecture.md §4.3)
        log.info("메일을 파일로 저장했습니다: {}", directory.resolve(id + ".*").toAbsolutePath());
        return new MailSendResult(id);
    }

    private void write(String name, String content) throws IOException {
        Files.writeString(directory.resolve(name), content == null ? "" : content, StandardCharsets.UTF_8);
    }

    private static String meta(OutgoingMail mail) {
        StringBuilder meta = new StringBuilder()
                .append("From: ")
                .append(mail.from())
                .append('\n')
                .append("To: ")
                .append(mail.to())
                .append('\n')
                .append("Subject: ")
                .append(mail.subject())
                .append('\n');
        mail.headers()
                .forEach((name, value) ->
                        meta.append(name).append(": ").append(value).append('\n'));
        return meta.toString();
    }

    Path directory() {
        return directory;
    }
}
