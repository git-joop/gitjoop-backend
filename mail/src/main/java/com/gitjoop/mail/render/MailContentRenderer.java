package com.gitjoop.mail.render;

import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.OperatorAlertView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class MailContentRenderer {

    static final String DAILY_HTML = "mail/daily.html";
    static final String DAILY_TEXT = "mail/daily.txt";
    static final String VERIFY_HTML = "mail/verify.html";
    static final String VERIFY_TEXT = "mail/verify.txt";
    static final String WELCOME_HTML = "mail/welcome.html";
    static final String WELCOME_TEXT = "mail/welcome.txt";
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

    public RenderedMail welcome(@Nullable DigestView digest, String unsubscribeUrl, boolean previewMode) {
        Map<String, Object> model = new HashMap<>();
        model.put("digest", digest == null || digest.empty() ? null : digest);
        model.put("unsubscribeUrl", unsubscribeUrl);
        model.put("previewMode", previewMode);
        model.put("site", site);
        model.put("theme", theme);
        return new RenderedMail(
                "[" + site.name() + "] 구독을 환영해요",
                renderer.render(WELCOME_HTML, model),
                renderer.render(WELCOME_TEXT, model));
    }

    public RenderedMail operatorAlert(OperatorAlertView alert) {
        Map<String, Object> model = Map.of("alert", alert, "site", site);
        String subject = "[" + site.name() + " 운영] " + alert.typeLabel() + " " + MONTH_DAY.format(alert.date());
        return new RenderedMail(subject, null, renderer.render(OPERATOR_ALERT_TEXT, model));
    }
}
