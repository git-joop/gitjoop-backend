package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.view.admin.AdminConfirmView;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * TE-012: F-037 배치 실행 — 미리보기 모드를 끈 운영 앱.
 *
 * <p>확인 화면은 앱 설정({@code gitjoop.mail.preview-mode=false})을 보고 컨트롤러가 정하므로, 다른 인수 테스트처럼 설정을 바꾼
 * 단계 객체로 흉내 낼 수 없다. 그래서 이 클래스만 설정 하나를 더해 <b>앱을 따로 하나 더 띄운다</b>(Spring 테스트 컨텍스트가
 * 하나 더 생김). DB 컨테이너는 같은 것을 쓰고, 테스트마다 비우는 것은 다른 인수 테스트와 같다.
 * (기본 클래스의 "속성을 더하지 않는다"와 다른 선택이라 gitjoop-docs#118로 알렸다. #75 TE-008 accent 테스트와 같은 방식.)
 */
@TestPropertySource(properties = "gitjoop.mail.preview-mode=false")
class AdminBatchConfirmAcceptanceTest extends AdminAcceptanceSupport {

    private static final LocalDate YESTERDAY = LocalDate.of(2026, 11, 24);

    @Autowired
    private GitjoopProperties properties;

    @Test
    @DisplayName("F-037: 미리보기 모드를 끈 앱에서 confirm 없이 POST하면 확인 화면이고 메일 0통, confirm=yes로 다시 POST하면 활성 구독자마다 1통")
    void confirmBeforeSendingToSubscribers() throws Exception {
        assertThat(properties.mail().previewMode()).as("이 앱은 미리보기 모드가 꺼져 있다").isFalse();
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        data.activeSubscriber("bob@example.com");

        Page confirm = adminPost("/admin/batch", "date", YESTERDAY.toString());

        assertThat(confirm.status()).isEqualTo(200);
        assertThat(confirm.view()).isEqualTo("admin/confirm");
        AdminConfirmView view = confirm.model("confirm", AdminConfirmView.class);
        assertThat(view.dateValue()).isEqualTo(YESTERDAY.toString());
        assertThat(confirm.html()).contains("name=\"confirm\"").contains("value=\"yes\"");
        AdminAccessAcceptanceTest.assertProductionBandOnTop("/admin/batch (확인)", confirm.html());
        assertThat(mailSender.sent()).as("메일 0통").isEmpty();
        assertThat(runRows(YESTERDAY)).as("배치가 돌지 않음").isZero();
        assertThat(trending.calls()).isZero();

        Page started = adminPost("/admin/batch", "date", YESTERDAY.toString(), "confirm", "yes");

        assertThat(started.status()).isEqualTo(303);
        assertThat(started.location()).isEqualTo("/admin/runs/" + YESTERDAY + "?notice=BATCH_STARTED");
        assertThat(status(YESTERDAY)).isEqualTo("SENT");
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
        assertThat(dailyMailsTo("bob@example.com")).hasSize(1);
        assertThat(dailyMailsTo(OPERATOR)).as("미리보기 메일은 가지 않는다").isEmpty();
        assertThat(dailyMails()).hasSize(2);
    }

    @Test
    @DisplayName("F-037: 미리보기 모드를 끈 앱에서도 보낸 날을 confirm=yes로 다시 실행하면 안내만 나오고 구독자에게 두 번 가지 않는다")
    void confirmedRerunDoesNotSendTwice() throws Exception {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        adminPost("/admin/batch", "date", YESTERDAY.toString(), "confirm", "yes");
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);

        Page again = adminPost("/admin/batch", "date", YESTERDAY.toString(), "confirm", "yes");

        assertThat(again.location()).isEqualTo("/admin/runs/" + YESTERDAY + "?notice=BATCH_ALREADY_SENT");
        assertThat(follow(again).html()).contains("이미 발송했거나 발송 중인 날");
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
    }
}
