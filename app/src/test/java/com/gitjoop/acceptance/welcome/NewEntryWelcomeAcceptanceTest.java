package com.gitjoop.acceptance.welcome;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.newSection;
import static com.gitjoop.acceptance.support.MultiDayRunner.stayLines;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-023: 가장 최근 공개된 날이 새로 들어온 레포 0개인 날일 때의 환영 메일(F-042, DEC-3). 하루는 {@link MultiDayRunner}가 실제 하루
 * 배치로 돌리고, 구독은 신청 → 인증 메일 링크 → 확인으로 마친다.
 */
class NewEntryWelcomeAcceptanceTest extends AcceptanceTest {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_2 = LocalDate.of(2026, 12, 2);
    private static final String READER = "new-entry-reader@example.com";

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    @Test
    @DisplayName("F-042: 가장 최근 공개된 날이 0개인 날이면 환영 메일에 빈손 안내와 계속 있는 레포가 들어 있다")
    void welcomeMailOnNoNewEntryDay() throws Exception {
        List<String> top = names("same", "k", 10);
        days.runDay(DEC_1, list(top));
        days.runDay(DEC_2, list(top));

        OutgoingMail welcome = subscribeAndReceiveWelcome(READER);

        assertThat(welcome.text())
                .contains("아래는 12월 2일 (수) 메일이에요.")
                .contains("오늘은 탑10에 새로 들어온 레포가 없어요")
                .contains("탑10이 어제와 비슷해요. 계속 있는 레포만 아래에 모았어요.");
        assertThat(welcome.html()).as("환영 메일 빈손 그림").contains("alt=\"" + MoleFace.EMPTY_HANDED.alt() + "\"");
        assertThat(newSection(welcome.text())).as("환영 메일 새로 들어온 레포 섹션 없음").isEmpty();
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < top.size(); i++) {
            expected.add((i + 1) + "위 " + top.get(i) + " 2일째 · 순위 그대로");
        }
        assertThat(stayLines(welcome.text())).as("환영 메일 계속 있는 레포 줄").isEqualTo(expected);
    }

    private OutgoingMail subscribeAndReceiveWelcome(String email) throws Exception {
        mvc.perform(post("/subscribe").param("email", email).param("consent", "true"))
                .andReturn();
        List<SentMail> verify = mailSender.sentTo(email);
        assertThat(verify).as("%s 인증 메일", email).hasSize(1);
        Matcher token = MailLinks.VERIFY_URL.matcher(verify.getFirst().mail().text());
        assertThat(token.find()).as("인증 메일의 인증 주소").isTrue();
        mvc.perform(post("/subscribe/verify").param("token", token.group(1))).andReturn();
        List<OutgoingMail> welcome = mailSender.sentTo(email).stream()
                .map(SentMail::mail)
                .filter(m -> m.subject().equals("[깃줍] 구독을 환영해요"))
                .toList();
        assertThat(welcome).as("%s 환영 메일", email).hasSize(1);
        return welcome.getFirst();
    }
}
