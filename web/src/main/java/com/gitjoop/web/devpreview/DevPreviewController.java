package com.gitjoop.web.devpreview;

import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.FormSamples;
import com.gitjoop.core.sample.HomeSamples;
import com.gitjoop.core.sample.InquirySamples;
import com.gitjoop.core.sample.RepoArchiveSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeForm;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.render.RenderedMail;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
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

@Controller
@Profile("local")
public class DevPreviewController {

    static final String PREFIX = "/_dev/preview";
    private static final String DEFAULT = "default";

    private final DigestSamples samples;
    private final HomeSamples homes;
    private final ArchiveSamples archives;
    private final RepoArchiveSamples repoArchives = new RepoArchiveSamples();
    private final RepoPageSamples repoPages;
    private final FormSamples forms;
    private final InquirySamples inquiries = new InquirySamples();
    private final AdminSamples admins;
    private final SiteView site;
    private final MailContentRenderer mailRenderer;
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public DevPreviewController(SiteView site, ThemeView theme, MailTemplateRenderer mailRenderer) {
        this.samples = new DigestSamples(site.baseUrl());
        this.homes = new HomeSamples(site.baseUrl());
        this.archives = new ArchiveSamples(site.baseUrl());
        this.repoPages = new RepoPageSamples(site.baseUrl());
        this.forms = new FormSamples();
        this.admins = new AdminSamples(site.baseUrl());
        this.site = site;
        this.mailRenderer = new MailContentRenderer(mailRenderer, site, theme);
        registerPages();
        registerAdminPages();
        registerMails();
    }

    private record Entry(
            List<String> scenarios,
            @Nullable BiConsumer<String, Map<String, Object>> model,
            @Nullable Function<String, String> mailBody) {}

    private void add(String template, List<String> scenarios, BiConsumer<String, Map<String, Object>> model) {
        entries.put(template, new Entry(scenarios, model, null));
    }

    private void registerPages() {
        add("pages/home", HomeSamples.SCENARIOS, (s, m) -> {
            m.put("form", SubscribeForm.blank());
            m.put("latest", homes.home(s));
        });
        add("pages/subscribe", List.of("blank", "invalid-email", "consent-required"), (s, m) -> {
            m.put("form", forms.form(s));
            m.put("errors", forms.formErrors(s));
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
        add(
                "pages/repo-archive",
                RepoArchiveSamples.SCENARIOS,
                (s, m) -> m.put("repoArchive", repoArchives.repoArchive(s)));
        add("pages/archive-list", ArchiveSamples.SCENARIOS, (s, m) -> m.put("archive", archives.archive(s)));
        add(
                "pages/archive-detail",
                List.of("full", "preview", "small", "empty-handed"),
                (s, m) -> m.put("digest", samples.digest(s)));
        add("pages/repo", RepoPageSamples.SCENARIOS, (s, m) -> m.put("repo", repoPages.repoPage(s)));
        add("pages/privacy", List.of(DEFAULT), (s, m) -> {});
        add("pages/contact", InquirySamples.SCENARIOS, (s, m) -> m.put("inquiry", inquiries.inquiry(s)));
        add("pages/contact-sent", List.of(DEFAULT), (s, m) -> {});
        add("error/404", List.of(DEFAULT), (s, m) -> {});
        add("error/500", List.of(DEFAULT), (s, m) -> {});
    }

    private void registerAdminPages() {
        addAdmin("admin/overview", "overview", List.of(DEFAULT, "empty"), admins::adminOverview);
        addAdmin("admin/runs", "runs", List.of("list", "list-production", "empty"), admins::adminRuns);
        addAdmin("admin/run", "run", List.of("sent", "failed", "running", "none"), admins::adminRun);
        addAdmin("admin/input", "input", List.of(DEFAULT, "none"), admins::adminInput);
        addAdmin("admin/settings", "settings", List.of("production", "development"), admins::adminSettings);
        addAdmin("admin/confirm", "confirm", List.of(DEFAULT), admins::adminConfirm);
        addAdmin("admin/repos", "repos", List.of("list", "search", "empty"), admins::adminRepos);
        addAdmin(
                "admin/repo",
                "repo",
                List.of("described", "hidden", "none", "corrected", "correction-error"),
                admins::adminRepo);
        addAdmin("admin/inquiries", "inquiries", List.of("list", "filtered", "empty"), admins::adminInquiries);
    }

    private void addAdmin(
            String template,
            String modelName,
            List<String> scenarios,
            Function<String, AdminSamples.AdminScreen<?>> screen) {
        add(template, scenarios, (s, m) -> {
            AdminSamples.AdminScreen<?> x = screen.apply(s);
            m.put("admin", x.admin());
            m.put("notice", x.notice());
            m.put(modelName, x.model());
        });
    }

    private void registerMails() {
        List<String> digestScenarios = List.of("full", "preview", "small", "empty-handed");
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
        List<String> welcomeScenarios = List.of("latest", "empty", "preview-mode");
        addMail("mail/welcome.html", welcomeScenarios, s -> welcome(s).html());
        addMail("mail/welcome.txt", welcomeScenarios, s -> welcome(s).text());
    }

    private RenderedMail welcome(String scenario) {
        DigestView digest = switch (scenario) {
            case "latest" -> samples.digestFull();
            case "preview-mode" -> samples.digestPreview();
            default -> null;
        };
        return mailRenderer.welcome(digest, unsubscribeUrl(), scenario.equals("preview-mode"));
    }

    private void addMail(String template, List<String> scenarios, Function<String, String> body) {
        entries.put(template, new Entry(scenarios, null, body));
    }

    String unsubscribeUrl() {
        return site.baseUrl() + "/unsubscribe?token=sample-unsubscribe-token";
    }

    String verifyUrl() {
        return site.baseUrl() + "/subscribe/verify?token=sample-verify-token";
    }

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
        Objects.requireNonNull(entry.model()).accept(chosen, values);
        model.addAllAttributes(values);
        return template;
    }

    Map<String, List<String>> scenarios() {
        Map<String, List<String>> result = new LinkedHashMap<>();
        entries.forEach((k, v) -> result.put(k, v.scenarios()));
        return result;
    }
}
