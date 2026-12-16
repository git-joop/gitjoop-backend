package com.gitjoop.mail.render;

import static com.gitjoop.mail.support.MailTestSupport.BASE_URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.sample.AlertSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.OperatorAlertView;
import com.gitjoop.mail.support.MailTestSupport;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

/** 메일 3종의 제목·모델·본문. 본문은 실제 템플릿(FE-004) 문구로 확인한다. */
class MailContentRendererTest {

    private final DigestSamples samples = new DigestSamples(BASE_URL);
    private final AlertSamples alerts = new AlertSamples();
    private final MailContentRenderer contents = MailTestSupport.contents();

    @ParameterizedTest
    @EnumSource(AlertType.class)
    void 운영자_알림_제목의_종류_문구는_AlertType_label이다(AlertType type) {
        RenderedMail mail =
                contents.operatorAlert(new OperatorAlertView(type, type.label(), LocalDate.of(2026, 11, 5), "내용"));

        assertThat(mail.subject()).isEqualTo("[깃줍 운영] " + type.label() + " 11/5");
        assertThat(mail.html()).isNull();
        assertThat(mail.text()).isNotBlank();
    }

    @Test
    void 운영자_알림_제목_예시() {
        RenderedMail mail = contents.operatorAlert(alerts.alert(AlertType.COLLECT_FAILED));

        assertThat(mail.subject()).isEqualTo("[깃줍 운영] 수집 실패 11/25");
    }

    @Test
    void 매일_메일은_digest_제목을_쓰고_HTML과_텍스트를_만든다() {
        DigestView digest = samples.digestFull();

        RenderedMail mail = contents.daily(digest, BASE_URL + "/unsubscribe?token=t");

        assertThat(mail.subject()).isEqualTo(digest.subject());
        // 실제 템플릿(FE-004) 문구: 숨은 preheader, 날짜, 수신 거부 링크
        assertThat(mail.html())
                .contains(
                        digest.preheader(),
                        digest.dateLabel(),
                        "href=\"" + BASE_URL + "/unsubscribe?token=t\"",
                        "수신 거부");
        assertThat(mail.text()).contains("깃줍 · " + digest.dateLabel(), "수신 거부: " + BASE_URL + "/unsubscribe?token=t");
    }

    @Test
    void 인증_메일_제목과_본문() {
        RenderedMail mail = contents.verification(BASE_URL + "/subscribe/verify?token=v");

        assertThat(mail.subject()).isEqualTo("[깃줍] 구독 인증을 완료해 주세요");
        // 실제 템플릿(FE-004) 문구와 인증 주소
        assertThat(mail.html()).contains("href=\"" + BASE_URL + "/subscribe/verify?token=v\"", "구독 확인");
        assertThat(mail.text()).contains("깃줍 구독 인증", "\"구독 확인\" 버튼", BASE_URL + "/subscribe/verify?token=v", "24시간");
    }

    @Test
    void 환영_메일에_탑10이_빈_digest를_넘기면_digest_null과_같은_HTML_텍스트를_만든다() {
        DigestView full = samples.digestFull();
        DigestView empty = new DigestView(
                full.date(),
                full.dateLabel(),
                full.shortDateLabel(),
                full.preview(),
                full.subject(),
                full.preheader(),
                0,
                full.countLabel(),
                List.of(),
                List.of(),
                null,
                full.archiveUrl(),
                full.pageUrl(),
                0,
                List.of());
        assertThat(empty.empty()).isTrue();
        String unsubscribe = BASE_URL + "/unsubscribe?token=t";

        for (boolean previewMode : new boolean[] {false, true}) {
            RenderedMail fromEmpty = contents.welcome(empty, unsubscribe, previewMode);
            RenderedMail fromNull = contents.welcome(null, unsubscribe, previewMode);

            assertThat(fromEmpty).isEqualTo(fromNull);
            assertThat(fromEmpty.html())
                    .contains("첫 메일이 나가면 아침 8시에 보내 드릴게요.")
                    .contains("매일 아침 8시에 GitHub Trending 탑10을 보내 드려요.")
                    .doesNotContain(full.dateLabel() + " 메일의 탑10")
                    .doesNotContain("오늘의 탑10");
            assertThat(fromEmpty.text())
                    .contains("첫 메일이 나가면 아침 8시에 보내 드릴게요.")
                    .doesNotContain(full.dateLabel() + " 메일의 탑10")
                    .doesNotContain("오늘의 탑10");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void 템플릿에_02_architecture_6_4의_모델을_넘긴다() {
        MailTemplateRenderer renderer = mock(MailTemplateRenderer.class);
        when(renderer.render(ArgumentMatchers.anyString(), anyMap())).thenReturn("x");
        MailContentRenderer c = new MailContentRenderer(renderer, MailTestSupport.site(), MailTestSupport.theme());
        DigestView digest = samples.digestPreview();
        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);

        c.daily(digest, BASE_URL + "/unsubscribe?token=t");
        verify(renderer).render(eq("mail/daily.html"), model.capture());
        assertThat(model.getValue())
                .containsEntry("digest", digest) // digest.preheader로 숨은 preheader를 출력한다 (FE-004)
                .containsEntry("unsubscribeUrl", BASE_URL + "/unsubscribe?token=t")
                .containsEntry("site", MailTestSupport.site())
                .containsEntry("theme", MailTestSupport.theme());

        c.verification(BASE_URL + "/subscribe/verify?token=v");
        verify(renderer).render(eq("mail/verify.txt"), model.capture());
        assertThat(model.getValue())
                .containsEntry("verifyUrl", BASE_URL + "/subscribe/verify?token=v")
                .containsKeys("site", "theme");

        OperatorAlertView alert = alerts.alert(AlertType.AI_COST_LIMIT);
        c.operatorAlert(alert);
        verify(renderer).render(eq("mail/operator-alert.txt"), model.capture());
        assertThat(model.getValue()).containsEntry("alert", alert).containsKey("site");
    }
}
