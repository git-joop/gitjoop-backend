package com.gitjoop.web.devpreview;

import com.gitjoop.core.view.AlertType;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeForm;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.core.view.sample.SampleViews;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

/**
 * 프론트엔드용 미리 보기 (05-tickets.md §3.1). {@code local} 프로필에서만 열린다.
 *
 * <p>{@code GET /_dev/preview/{템플릿 경로}?scenario={이름}}. 시나리오를 빼면 첫 번째 시나리오를 쓴다.
 * 웹 템플릿은 실제 화면처럼 뷰로 렌더링하고(공통 모델 속성 포함), 메일 템플릿({@code .html}, {@code .txt})은
 * 실제 발송과 같은 {@link MailContentRenderer}(정기 메일·인증 메일·운영자 알림)가 만든 {@code RenderedMail}의 HTML·텍스트를
 * 그대로 돌려준다. 목록은 {@code GET /_dev/preview}.
 */
@Controller
@Profile("local")
public class DevPreviewController {

    static final String PREFIX = "/_dev/preview";
    private static final String DEFAULT = "default";

    private final SampleViews samples;
    private final SiteView site;
    private final MailContentRenderer mailRenderer;
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public DevPreviewController(SiteView site, ThemeView theme, MailTemplateRenderer mailRenderer) {
        this.samples = new SampleViews(site.baseUrl());
        this.site = site;
        // 실제 발송과 같은 렌더러로 제목·본문을 만든다 (BE-025). 빈으로 받지 않는 것은 local 프로필의 web 슬라이스 테스트가
        // MailTemplateRenderer만 가져오기 때문이다(WebSliceTest). 같은 클래스·같은 입력이라 결과도 같다.
        this.mailRenderer = new MailContentRenderer(mailRenderer, site, theme);
        registerPages();
        registerAdminPages();
        registerMails();
    }

    /**
     * 템플릿 경로 → 시나리오 목록과, 웹 템플릿이면 모델 만들기({@code model}), 메일이면 본문 만들기({@code mailBody}).
     */
    private record Entry(
            List<String> scenarios, BiConsumer<String, Map<String, Object>> model, Function<String, String> mailBody) {}

    private void add(String template, List<String> scenarios, BiConsumer<String, Map<String, Object>> model) {
        entries.put(template, new Entry(scenarios, model, null));
    }

    private void registerPages() {
        add("pages/home", List.of("latest", "none"), (s, m) -> {
            m.put("form", SubscribeForm.blank());
            m.put("digest", samples.home(s));
        });
        add("pages/subscribe", List.of("blank", "invalid-email", "consent-required"), (s, m) -> {
            m.put("form", samples.form(s));
            m.put("errors", samples.formErrors(s));
        });
        add("pages/subscribe-sent", List.of(DEFAULT), (s, m) -> {});
        add("pages/verify", List.of(DEFAULT), (s, m) -> m.put("token", "sample-verify-token"));
        add(
                "pages/verify-done",
                List.of("preview-mode", "live"),
                (s, m) -> m.put("previewMode", s.equals("preview-mode")));
        add("pages/verify-expired", List.of(DEFAULT), (s, m) -> {});
        add("pages/unsubscribe", List.of(DEFAULT), (s, m) -> m.put("token", "sample-unsubscribe-token"));
        add("pages/unsubscribe-done", List.of(DEFAULT), (s, m) -> {});
        add("pages/archive-list", List.of("list", "empty"), (s, m) -> m.put("archive", samples.archive(s)));
        add("pages/archive-detail", List.of("full", "preview", "small"), (s, m) -> m.put("digest", samples.digest(s)));
        add("pages/repo", List.of("with-intro", "no-intro"), (s, m) -> m.put("repo", samples.repo(s)));
        add("pages/privacy", List.of(DEFAULT), (s, m) -> {});
        add("error/404", List.of(DEFAULT), (s, m) -> {});
        add("error/500", List.of(DEFAULT), (s, m) -> {});
    }

    /** 관리 화면 (05-tickets.md §10.2): 공통 머리 {@code admin}, 안내 {@code notice}, 화면 모델. */
    private void registerAdminPages() {
        addAdmin("admin/runs", "runs", List.of("list", "list-production", "empty"), samples::adminRuns);
        addAdmin("admin/run", "run", List.of("sent", "failed", "running", "none"), samples::adminRun);
        addAdmin("admin/input", "input", List.of(DEFAULT, "none"), samples::adminInput);
        addAdmin("admin/settings", "settings", List.of("production", "development"), samples::adminSettings);
        addAdmin("admin/confirm", "confirm", List.of(DEFAULT), samples::adminConfirm);
    }

    private void addAdmin(
            String template,
            String modelName,
            List<String> scenarios,
            Function<String, SampleViews.AdminScreen<?>> screen) {
        add(template, scenarios, (s, m) -> {
            SampleViews.AdminScreen<?> x = screen.apply(s);
            m.put("admin", x.admin());
            m.put("notice", x.notice());
            m.put(modelName, x.model());
        });
    }

    private void registerMails() {
        List<String> digestScenarios = List.of("full", "preview", "small");
        addMail(
                "mail/daily.html",
                digestScenarios,
                s -> mailRenderer.daily(samples.digest(s), unsubscribeUrl()).html());
        addMail(
                "mail/daily.txt",
                digestScenarios,
                s -> mailRenderer.daily(samples.digest(s), unsubscribeUrl()).text());
        addMail(
                "mail/verify.html",
                List.of(DEFAULT),
                s -> mailRenderer.verification(verifyUrl()).html());
        addMail(
                "mail/verify.txt",
                List.of(DEFAULT),
                s -> mailRenderer.verification(verifyUrl()).text());
        addMail(
                "mail/operator-alert.txt",
                Arrays.stream(AlertType.values()).map(SampleViews::scenarioName).toList(),
                s -> mailRenderer.operatorAlert(samples.alert(s)).text());
    }

    private void addMail(String template, List<String> scenarios, Function<String, String> body) {
        entries.put(template, new Entry(scenarios, null, body));
    }

    /** 정기 메일 미리 보기의 수신 거부 주소. */
    String unsubscribeUrl() {
        return site.baseUrl() + "/unsubscribe?token=sample-unsubscribe-token";
    }

    /** 인증 메일 미리 보기의 인증 주소. */
    String verifyUrl() {
        return site.baseUrl() + "/subscribe/verify?token=sample-verify-token";
    }

    /** 미리 보기 주소 목록 (템플릿 × 시나리오). */
    @GetMapping(PREFIX)
    public ResponseEntity<String> index() {
        StringBuilder html = new StringBuilder("<!DOCTYPE html><html lang=\"ko\"><head><meta charset=\"UTF-8\">"
                + "<title>미리 보기</title></head><body><h1>미리 보기</h1><ul>");
        entries.forEach((template, entry) -> {
            html.append("<li>").append(HtmlUtils.htmlEscape(template)).append(": ");
            for (String scenario : entry.scenarios()) {
                String url = PREFIX + "/" + template + "?scenario=" + scenario;
                html.append("<a href=\"")
                        .append(HtmlUtils.htmlEscape(url))
                        .append("\">")
                        .append(HtmlUtils.htmlEscape(scenario))
                        .append("</a> ");
            }
            html.append("</li>");
        });
        html.append("</ul></body></html>");
        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(html.toString());
    }

    @GetMapping(PREFIX + "/**")
    public Object preview(
            HttpServletRequest request,
            @RequestParam(name = "scenario", required = false) String scenario,
            Model model) {
        String template =
                request.getRequestURI().substring(request.getContextPath().length() + PREFIX.length() + 1);
        Entry entry = entries.get(template);
        if (entry == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "미리 보기 템플릿이 없습니다: " + template);
        }
        String chosen = scenario == null ? entry.scenarios().getFirst() : scenario;
        if (!entry.scenarios().contains(chosen)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, template + "에 '" + chosen + "' 시나리오가 없습니다. 가능한 값: " + entry.scenarios());
        }
        if (entry.mailBody() != null) {
            MediaType type = template.endsWith(".txt") ? MediaType.TEXT_PLAIN : MediaType.TEXT_HTML;
            return ResponseEntity.ok()
                    .contentType(new MediaType(type, StandardCharsets.UTF_8))
                    .body(entry.mailBody().apply(chosen));
        }
        Map<String, Object> values = new HashMap<>();
        entry.model().accept(chosen, values);
        model.addAllAttributes(values);
        return template;
    }

    /** 테스트용: 등록된 템플릿과 시나리오. */
    Map<String, List<String>> scenarios() {
        Map<String, List<String>> result = new LinkedHashMap<>();
        entries.forEach((k, v) -> result.put(k, v.scenarios()));
        return result;
    }
}
