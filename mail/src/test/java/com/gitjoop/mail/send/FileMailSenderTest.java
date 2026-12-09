package com.gitjoop.mail.send;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileMailSenderTest {

    @TempDir
    Path dir;

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-24T23:00:00Z"), ZoneId.of("Asia/Seoul"));

    @Test
    void HTML_텍스트_메타를_파일로_저장한다() throws IOException {
        FileMailSender sender = new FileMailSender(dir.resolve("mail"), clock);

        MailSendResult result = sender.send(new OutgoingMail(
                "from@x.test",
                "to@x.test",
                "제목",
                "<p>본문</p>",
                "본문",
                Map.of("List-Unsubscribe-Post", "List-Unsubscribe=One-Click")));

        assertThat(result.messageId()).startsWith("20261125-080000-000-");
        Path base = dir.resolve("mail");
        assertThat(Files.readString(base.resolve(result.messageId() + ".html"))).isEqualTo("<p>본문</p>");
        assertThat(Files.readString(base.resolve(result.messageId() + ".txt"))).isEqualTo("본문");
        assertThat(Files.readString(base.resolve(result.messageId() + ".meta.txt")))
                .contains("To: to@x.test", "Subject: 제목", "List-Unsubscribe-Post: List-Unsubscribe=One-Click");
    }

    @Test
    void 텍스트만_있는_메일은_HTML_파일을_쓰지_않고_ID가_겹치지_않는다() {
        FileMailSender sender = new FileMailSender(dir, clock);

        String first =
                sender.send(new OutgoingMail("f", "t", "s", null, "a", null)).messageId();
        String second =
                sender.send(new OutgoingMail("f", "t", "s", null, "b", null)).messageId();

        assertThat(first).isNotEqualTo(second);
        assertThat(dir.resolve(first + ".html")).doesNotExist();
        assertThat(dir.resolve(first + ".txt")).exists();
    }
}
