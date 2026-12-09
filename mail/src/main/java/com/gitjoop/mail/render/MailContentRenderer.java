package com.gitjoop.mail.render;

import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.OperatorAlertView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 메일 3종의 제목·본문을 만든다. 템플릿 이름·모델·제목은 02-architecture.md §6.4.
 *
 * <ul>
 *   <li>정기 메일: {@code mail/daily.html}·{@code .txt}, 모델 {@code digest}, {@code unsubscribeUrl}, {@code site},
 *       {@code theme}. 제목은 {@code digest.subject}. preheader는 {@code digest.preheader}로 템플릿에 넘어가고,
 *       숨은 preheader 요소는 템플릿(FE-004)이 출력한다.</li>
 *   <li>인증 메일: {@code mail/verify.html}·{@code .txt}, 모델 {@code verifyUrl}, {@code site}, {@code theme}.
 *       제목 {@code [{site.name}] 구독 인증을 완료해 주세요}.</li>
 *   <li>운영자 알림: {@code mail/operator-alert.txt}(텍스트만), 모델 {@code alert}, {@code site}.
 *       제목 {@code [{site.name} 운영] {AlertType.label()} {M/D}}.</li>
 * </ul>
 */
@Component
public class MailContentRenderer {

    static final String DAILY_HTML = "mail/daily.html";
    static final String DAILY_TEXT = "mail/daily.txt";
    static final String VERIFY_HTML = "mail/verify.html";
    static final String VERIFY_TEXT = "mail/verify.txt";
    static final String OPERATOR_ALERT_TEXT = "mail/operator-alert.txt";

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("M/d");

    private final MailTemplateRenderer renderer;
    private final SiteView site;
    private final ThemeView theme;

    public MailContentRenderer(MailTemplateRenderer renderer, SiteView site, ThemeView theme) {
        this.renderer = renderer;
        this.site = site;
        this.theme = theme;
    }

    /**
     * @param unsubscribeUrl 이 수신자의 수신 거부 주소 {@code {base}/unsubscribe?token=…}
     */
    public RenderedMail daily(DigestView digest, String unsubscribeUrl) {
        Map<String, Object> model =
                Map.of("digest", digest, "unsubscribeUrl", unsubscribeUrl, "site", site, "theme", theme);
        return new RenderedMail(
                digest.subject(), renderer.render(DAILY_HTML, model), renderer.render(DAILY_TEXT, model));
    }

    public RenderedMail verification(String verifyUrl) {
        Map<String, Object> model = Map.of("verifyUrl", verifyUrl, "site", site, "theme", theme);
        return new RenderedMail(
                "[" + site.name() + "] 구독 인증을 완료해 주세요",
                renderer.render(VERIFY_HTML, model),
                renderer.render(VERIFY_TEXT, model));
    }

    public RenderedMail operatorAlert(OperatorAlertView alert) {
        Map<String, Object> model = Map.of("alert", alert, "site", site);
        String subject = "[" + site.name() + " 운영] " + alert.typeLabel() + " " + MONTH_DAY.format(alert.date());
        return new RenderedMail(subject, null, renderer.render(OPERATOR_ALERT_TEXT, model));
    }
}
