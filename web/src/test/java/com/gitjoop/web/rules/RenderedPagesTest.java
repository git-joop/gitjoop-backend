package com.gitjoop.web.rules;

import static com.gitjoop.web.admin.access.AdminRequests.admin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.core.admin.AdminOverviewQuery;
import com.gitjoop.core.admin.AdminQueryService;
import com.gitjoop.core.admin.AdminRepoImageService;
import com.gitjoop.core.admin.AdminRepoQuery;
import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.archive.RepoArchiveQuery;
import com.gitjoop.core.archive.SitemapQuery;
import com.gitjoop.core.archive.SitemapUrl;
import com.gitjoop.core.inquiry.InquiryAdminService;
import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.port.AdminBatchPort;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.BatchStartResult;
import com.gitjoop.core.port.PreviewResendResult;
import com.gitjoop.core.port.ReanalyzeResult;
import com.gitjoop.core.port.RepoDescriptionPort;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.port.RepoDescriptionRunResult;
import com.gitjoop.core.port.RepoInfoRefreshPort;
import com.gitjoop.core.port.RepoInfoRefreshResult;
import com.gitjoop.core.repoimage.RepoImageQuery;
import com.gitjoop.core.repoimage.ServedRepoImage;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.HomeSamples;
import com.gitjoop.core.sample.InquirySamples;
import com.gitjoop.core.sample.RepoArchiveSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.sample.SampleCommon;
import com.gitjoop.core.subscription.ActivationResult;
import com.gitjoop.core.subscription.SubscribeResult;
import com.gitjoop.core.subscription.SubscriptionService;
import com.gitjoop.core.subscription.VerificationCheck;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeError;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.render.RenderedMail;
import com.gitjoop.mail.send.DailyMailService;
import com.gitjoop.mail.send.OutgoingMail;
import com.gitjoop.web.WebSliceTest;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.context.annotation.AnnotationBeanNameGenerator;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.stereotype.Controller;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * 렌더링 결과 검사 (06-code-rules.md §2.1, §4 R-1~R-8, W-4, FS-2). 모든 웹 경로와 화면(pages/·error/·admin/)을 실제 컨트롤러로
 * 부르고(서비스는 {@link WebSliceTest}의 목 빈이 {@link DigestSamples} 등 가짜 데이터를 돌려줌), 미리 보기({@code local} 프로필)로 모든 템플릿·시나리오를
 * 한 번 더 그려 jsoup으로 본다. 경로 목록은 이 테스트가 갖고, 운영 컨트롤러의 GET 경로와 같은지 비교한다(경로가 늘면 실패).
 */
@WebSliceTest
@ActiveProfiles("local")
@Import(RenderedPagesTest.ProductionControllers.class)
class RenderedPagesTest {

    static final Path TEMPLATES = Path.of("src/main/resources/templates");
    static final String HOST = "localhost";
    static final String ORIGIN = "http://localhost";

    /**
     * 이 테스트가 그리는 GET 경로(운영 컨트롤러의 매핑 모양)와 응답 종류. {@link Kind#PAGE}는 HTML(메일 미리 보기는 그린 뒤 메일로 본다),
     * {@link Kind#IMAGE}는 그림을 주는 경로다(06 §4 R 규칙 아래 그림 경로 줄, gitjoop-docs#182). {@link Kind#CRAWLER}는 검색 로봇이 읽는
     * 경로다(그 아래 줄, BE-154).
     */
    static final Map<String, Kind> ROUTES = Map.ofEntries(
            Map.entry("/", Kind.PAGE),
            Map.entry("/archive", Kind.PAGE),
            Map.entry("/archive/dates", Kind.PAGE),
            Map.entry("/archive/{date}", Kind.PAGE),
            Map.entry("/repos/{owner}/{name}", Kind.PAGE),
            Map.entry("/repo-images/{file}", Kind.IMAGE),
            Map.entry("/sitemap.xml", Kind.CRAWLER),
            Map.entry("/robots.txt", Kind.CRAWLER),
            Map.entry("/privacy", Kind.PAGE),
            Map.entry("/contact", Kind.PAGE),
            Map.entry("/contact/sent", Kind.PAGE),
            Map.entry("/subscribe", Kind.PAGE),
            Map.entry("/subscribe/sent", Kind.PAGE),
            Map.entry("/subscribe/verify", Kind.PAGE),
            Map.entry("/unsubscribe", Kind.PAGE),
            Map.entry("/unsubscribe/done", Kind.PAGE),
            Map.entry("/admin", Kind.PAGE),
            Map.entry("/admin/runs", Kind.PAGE),
            Map.entry("/admin/runs/{date}", Kind.PAGE),
            Map.entry("/admin/runs/{date}/mail", Kind.PAGE),
            Map.entry("/admin/runs/{date}/repos/{owner}/{name}/input", Kind.PAGE),
            Map.entry("/admin/settings", Kind.PAGE),
            Map.entry("/admin/repos", Kind.PAGE),
            Map.entry("/admin/repos/{owner}/{name}", Kind.PAGE),
            Map.entry("/admin/repos/{owner}/{name}/image", Kind.IMAGE),
            Map.entry("/admin/inquiries", Kind.PAGE),
            Map.entry("/_dev/preview", Kind.PAGE),
            Map.entry("/_dev/preview/**", Kind.PAGE),
            Map.entry("/error", Kind.PAGE));

    @Autowired
    MockMvc mvc;

    @Autowired
    RequestMappingHandlerMapping mappings;

    @Autowired
    SiteView site;

    @Autowired
    ThemeView theme;

    @Autowired
    MailTemplateRenderer templateRenderer;

    @Autowired
    ArchiveQueryService archive;

    @Autowired
    RepoArchiveQuery repoArchive;

    @Autowired
    SitemapQuery sitemap;

    @Autowired
    RepoImageQuery repoImages;

    @Autowired
    SubscriptionService subscriptions;

    @Autowired
    InquiryService inquiries;

    @Autowired
    AdminQueryService query;

    @Autowired
    AdminOverviewQuery overviewQuery;

    @Autowired
    AdminBatchPort batch;

    @Autowired
    InquiryAdminService inquiryAdmin;

    @Autowired
    AdminRepoQuery repoQuery;

    @Autowired
    AdminRepoImageService repoImageAdmin;

    @Autowired
    RepoInfoRefreshPort repoInfo;

    @Autowired
    RepoDescriptionPort repoDescriptions;

    @Autowired
    DailyMailService mail;

    DigestSamples samples;
    ArchiveSamples archives;
    RepoPageSamples repoPages;
    final RepoArchiveSamples repoArchives = new RepoArchiveSamples();
    AdminSamples admins;

    /** 그린 결과 하나. {@code view}는 템플릿 이름(메일·문자열·그림 응답이면 null). */
    record Rendered(
            String name,
            String route,
            int status,
            String view,
            String contentType,
            String body,
            Map<String, Object> model,
            Kind kind) {}

    enum Kind {
        PAGE,
        MAIL_HTML,
        MAIL_TEXT,
        IMAGE,
        CRAWLER
    }

    /**
     * {@code local}에 없는 운영 컨트롤러({@code @Profile("!local & !dev")})도 함께 띄운다. 프로필 없는 환경으로 스캔해 아직 없는 것만
     * 더하므로, 미리 보기와 운영 전용 경로를 한 번에 그리고 경로 목록과 비교할 수 있다. 프로필별 404는 app 테스트가 본다.
     */
    static class ProductionControllers implements ImportBeanDefinitionRegistrar {

        @Override
        public void registerBeanDefinitions(AnnotationMetadata metadata, BeanDefinitionRegistry registry) {
            var scanner = new ClassPathScanningCandidateComponentProvider(false, new MockEnvironment());
            scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
            for (BeanDefinition found : scanner.findCandidateComponents("com.gitjoop.web")) {
                String name = AnnotationBeanNameGenerator.INSTANCE.generateBeanName(found, registry);
                if (!String.valueOf(found.getResourceDescription()).contains("/test/")
                        && !registry.containsBeanDefinition(name)) {
                    registry.registerBeanDefinition(name, found);
                }
            }
        }
    }

    @BeforeEach
    void fakeData() {
        samples = new DigestSamples(site.baseUrl());
        archives = new ArchiveSamples(site.baseUrl());
        repoPages = new RepoPageSamples(site.baseUrl());
        admins = new AdminSamples(site.baseUrl());
        given(archive.home()).willReturn(Optional.ofNullable(new HomeSamples(site.baseUrl()).home("latest")));
        given(archive.archive(null)).willReturn(archives.archive("list"));
        given(archive.archive(anyString())).willReturn(archives.archive("month"));
        given(repoArchive.archive(any(), any(), any(), any(), any())).willReturn(repoArchives.repoArchive("repos"));
        given(archive.digest(any())).willReturn(Optional.of(samples.digestFull()));
        given(archive.repoPage(anyString(), anyString(), any())).willReturn(Optional.of(repoPages.repoPage("repo")));
        given(sitemap.urls())
                .willReturn(List.of(
                        new SitemapUrl(site.baseUrl() + "/", LocalDate.of(2026, 12, 9)),
                        new SitemapUrl(site.baseUrl() + "/archive/dates", null)));
        given(repoImages.served(anyLong(), anyString(), anyString()))
                .willReturn(Optional.of(new ServedRepoImage(smallPng(), "image/png")));
        given(subscriptions.checkVerification(any())).willReturn(VerificationCheck.VALID);
        given(subscriptions.activate(any())).willReturn(ActivationResult.ACTIVATED);
        given(subscriptions.hasSubscriberFor(any())).willReturn(true);
        given(subscriptions.subscribe(any(), anyBoolean()))
                .willReturn(SubscribeResult.rejected(Set.of(SubscribeError.INVALID_EMAIL)));
        adminScreen(admins.adminRuns("list"));
        given(overviewQuery.overview())
                .willReturn(admins.adminOverview("default").model());
        given(query.runList(any())).willReturn(admins.adminRuns("list").model());
        given(query.runDetail(any(), any())).willReturn(admins.adminRun("sent").model());
        given(query.mailDigest(any())).willReturn(Optional.of(samples.digestPreview()));
        given(query.inputView(any(), any(), any()))
                .willReturn(Optional.of(admins.adminInput("default").model()));
        given(query.settings()).willReturn(admins.adminSettings("production").model());
        given(query.batchNeedsConfirmation()).willReturn(true);
        given(query.confirm(any())).willReturn(admins.adminConfirm("default").model());
        given(batch.runningDates()).willReturn(Set.of());
        given(batch.analysisInput(any(), any())).willReturn(Optional.empty());
        given(batch.startDailyBatch(any())).willReturn(BatchStartResult.STARTED);
        given(batch.reanalyze(any(), any())).willReturn(ReanalyzeResult.DONE);
        given(batch.resendPreview(any())).willReturn(PreviewResendResult.SENT);
        willAnswer(call -> previewMail(call.getArgument(0))).given(mail).composePreview(any());
        given(repoQuery.repoList(any())).willReturn(admins.adminRepos("list").model());
        given(repoQuery.repoPage(anyString(), anyString()))
                .willReturn(Optional.of(admins.adminRepo("described").model()));
        given(repoImageAdmin.image(anyString())).willReturn(Optional.of(new ServedRepoImage(smallPng(), "image/png")));
        given(repoQuery.archivedFullName(anyString(), anyString())).willReturn(Optional.of("acme/turbo-lint"));
        given(repoImageAdmin.setHidden(anyString(), anyBoolean())).willReturn(Optional.of(AdminNotice.IMAGE_HIDDEN));
        given(inquiryAdmin.list(any(), any()))
                .willReturn(admins.adminInquiries("list").model());
        given(inquiryAdmin.setChecked(anyLong(), anyBoolean())).willReturn(true);
        given(repoInfo.refreshRepoInfoNow()).willReturn(RepoInfoRefreshResult.STARTED);
        given(repoDescriptions.runRepoDescriptionsNow()).willReturn(RepoDescriptionRunResult.STARTED);
        given(repoDescriptions.regenerateDescription(anyString())).willReturn(RepoDescriptionRegenerateResult.DONE);
    }

    OutgoingMail previewMail(DigestView digest) {
        RenderedMail m = new MailContentRenderer(templateRenderer, site, theme)
                .daily(digest, site.baseUrl() + "/unsubscribe?token=preview");
        return new OutgoingMail(
                "from@gitjoop.test", "operator@gitjoop.test", m.subject(), m.html(), m.text(), Map.of());
    }

    static byte[] smallPng() {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB), "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    void adminScreen(AdminSamples.AdminScreen<?> screen) {
        given(query.header()).willReturn(screen.admin());
    }

    // ── 그리기 ────────────────────────────────────────────────

    Rendered render(String name, String route, MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mvc.perform(request).andReturn();
        var mav = result.getModelAndView();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String type = String.valueOf(result.getResponse().getContentType());
        Kind declared = ROUTES.get(route);
        Kind kind = declared == Kind.IMAGE || declared == Kind.CRAWLER
                ? declared
                : name.contains("mail/") || route.endsWith("/mail")
                        ? (type.startsWith(MediaType.TEXT_PLAIN_VALUE) ? Kind.MAIL_TEXT : Kind.MAIL_HTML)
                        : Kind.PAGE;
        return new Rendered(
                name,
                route,
                result.getResponse().getStatus(),
                mav == null ? null : mav.getViewName(),
                type,
                body,
                mav == null ? Map.of() : mav.getModel(),
                kind);
    }

    static MockHttpServletRequestBuilder adminGet(String path) {
        return admin(get(path), HOST);
    }

    static MockHttpServletRequestBuilder adminPost(String path) {
        return admin(post(path), HOST).header(HttpHeaders.ORIGIN, ORIGIN);
    }

    static MockHttpServletRequestBuilder error(int status) {
        return get("/error")
                .accept(MediaType.TEXT_HTML)
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, status)
                .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/missing")
                .with(request -> {
                    request.setDispatcherType(DispatcherType.ERROR);
                    return request;
                });
    }

    /** 모든 경로·화면·시나리오를 그린 결과. */
    List<Rendered> renderAll() throws Exception {
        List<Rendered> out = new ArrayList<>();
        String day = SampleCommon.ADMIN_TODAY.toString();

        out.add(render("W1 첫 화면(latest)", "/", get("/")));
        given(archive.home()).willReturn(Optional.empty());
        out.add(render("W1 첫 화면(none)", "/", get("/")));
        for (String s : RepoArchiveSamples.SCENARIOS) {
            given(repoArchive.archive(any(), any(), any(), any(), any())).willReturn(repoArchives.repoArchive(s));
            out.add(render("W13 레포 아카이브(" + s + ")", "/archive", get("/archive")));
        }
        for (String s : ArchiveSamples.SCENARIOS) {
            given(archive.archive(any())).willReturn(archives.archive(s));
            String url = s.equals("month") ? "/archive/dates?month=2026-10" : "/archive/dates";
            out.add(render("W8 아카이브(" + s + ")", "/archive/dates", get(url)));
        }
        for (String s : List.of("full", "preview", "small", "empty-handed")) {
            given(archive.digest(any())).willReturn(Optional.of(samples.digest(s)));
            out.add(render("W9 날짜별(" + s + ")", "/archive/{date}", get("/archive/2025-11-25")));
        }
        given(archive.digest(any())).willReturn(Optional.empty());
        out.add(render("W12 날짜 없음", "/archive/{date}", get("/archive/2025-11-24")));
        for (String s : RepoPageSamples.SCENARIOS) {
            given(archive.repoPage(anyString(), anyString(), any())).willReturn(Optional.of(repoPages.repoPage(s)));
            out.add(render("W10 레포(" + s + ")", "/repos/{owner}/{name}", get("/repos/owner/repo")));
        }
        out.add(render("W11 개인정보 처리방침", "/privacy", get("/privacy")));
        out.add(render("레포 이미지", "/repo-images/{file}", get("/repo-images/1-0a1b2c3d.png")));

        out.add(render("사이트맵", "/sitemap.xml", get("/sitemap.xml")));
        out.add(render("robots.txt", "/robots.txt", get("/robots.txt")));

        out.add(render("W2 구독", "/subscribe", get("/subscribe")));
        for (SubscribeError e : SubscribeError.values()) {
            given(subscriptions.subscribe(any(), anyBoolean())).willReturn(SubscribeResult.rejected(Set.of(e)));
            out.add(render(
                    "W2 구독 오류(" + e + ")", "POST /subscribe", post("/subscribe").param("email", "x")));
        }
        given(subscriptions.subscribe(any(), anyBoolean()))
                .willReturn(SubscribeResult.rejected(Set.of(SubscribeError.values())));
        out.add(render("W2 구독 오류(전부)", "POST /subscribe", post("/subscribe")));
        out.add(render("W3 신청 안내", "/subscribe/sent", get("/subscribe/sent")));
        out.add(render(
                "W4a 구독 확인", "/subscribe/verify", get("/subscribe/verify").param("token", "t")));
        out.add(render(
                "W4 인증 완료", "POST /subscribe/verify", post("/subscribe/verify").param("token", "t")));
        given(subscriptions.checkVerification(any())).willReturn(VerificationCheck.INVALID);
        given(subscriptions.activate(any())).willReturn(ActivationResult.INVALID);
        out.add(render(
                "W5 만료(GET)", "/subscribe/verify", get("/subscribe/verify").param("token", "x")));
        out.add(render(
                "W5 만료(POST)",
                "POST /subscribe/verify",
                post("/subscribe/verify").param("token", "x")));
        out.add(render("W6 수신 거부 확인", "/unsubscribe", get("/unsubscribe").param("token", "t")));
        given(subscriptions.hasSubscriberFor(any())).willReturn(false);
        out.add(render("W7 모르는 토큰", "/unsubscribe", get("/unsubscribe").param("token", "x")));
        out.add(render("W7 수신 거부 완료", "/unsubscribe/done", get("/unsubscribe/done")));

        out.add(render("W14 문의", "/contact", get("/contact")));
        for (String s : List.of("empty", "too-long", "limited")) {
            given(inquiries.receive(any(), any(), any())).willReturn(Optional.of(new InquirySamples().inquiry(s)));
            out.add(render("W14 문의 오류(" + s + ")", "POST /contact", post("/contact")));
        }
        out.add(render("W15 문의를 보낸 뒤", "/contact/sent", get("/contact/sent")));

        out.add(render("W12 찾을 수 없음", "/error", error(404)));
        out.add(render("W13 서버 오류", "/error", error(500)));

        for (String s : List.of("default", "empty")) {
            var screen = admins.adminOverview(s);
            adminScreen(screen);
            given(overviewQuery.overview()).willReturn(screen.model());
            out.add(render("A8 운영 현황(" + s + ")", "/admin", noticed(adminGet("/admin"), screen)));
        }
        for (String s : List.of("list", "list-production", "empty")) {
            var screen = admins.adminRuns(s);
            adminScreen(screen);
            given(query.runList(any())).willReturn(screen.model());
            out.add(render("A1 날짜별 상태(" + s + ")", "/admin/runs", noticed(adminGet("/admin/runs"), screen)));
        }
        for (String s : List.of("sent", "failed", "running", "none")) {
            var screen = admins.adminRun(s);
            adminScreen(screen);
            given(query.runDetail(any(), any())).willReturn(screen.model());
            out.add(render(
                    "A2 날짜 상세(" + s + ")", "/admin/runs/{date}", noticed(adminGet("/admin/runs/" + day), screen)));
        }
        out.add(render("A3 메일 보기", "/admin/runs/{date}/mail", adminGet("/admin/runs/" + day + "/mail")));
        for (String s : List.of("default", "none")) {
            var screen = admins.adminInput(s);
            adminScreen(screen);
            given(query.inputView(any(), any(), any())).willReturn(Optional.of(screen.model()));
            out.add(render(
                    "A4 AI 입력(" + s + ")",
                    "/admin/runs/{date}/repos/{owner}/{name}/input",
                    noticed(adminGet("/admin/runs/" + day + "/repos/owner/repo/input"), screen)));
        }
        for (String s : List.of("production", "development")) {
            var screen = admins.adminSettings(s);
            adminScreen(screen);
            given(query.settings()).willReturn(screen.model());
            out.add(render("A5 설정(" + s + ")", "/admin/settings", noticed(adminGet("/admin/settings"), screen)));
        }
        var confirm = admins.adminConfirm("default");
        adminScreen(confirm);
        out.add(render("A 실행 확인", "POST /admin/batch", adminPost("/admin/batch").param("date", day)));
        for (String s : List.of("list", "search", "empty")) {
            var screen = admins.adminRepos(s);
            adminScreen(screen);
            given(repoQuery.repoList(any())).willReturn(screen.model());
            out.add(render("A6 레포(" + s + ")", "/admin/repos", noticed(adminGet("/admin/repos"), screen)));
        }
        for (String s : List.of("described", "hidden", "none", "corrected", "correction-error")) {
            var screen = admins.adminRepo(s);
            adminScreen(screen);
            given(repoQuery.repoPage(anyString(), anyString())).willReturn(Optional.of(screen.model()));
            out.add(render(
                    "A7 레포 상세(" + s + ")",
                    "/admin/repos/{owner}/{name}",
                    noticed(adminGet("/admin/repos/acme/turbo-lint"), screen)));
        }
        out.add(render(
                "관리용 레포 이미지", "/admin/repos/{owner}/{name}/image", adminGet("/admin/repos/acme/turbo-lint/image")));

        for (String s : List.of("list", "filtered", "empty")) {
            var screen = admins.adminInquiries(s);
            adminScreen(screen);
            given(inquiryAdmin.list(any(), any())).willReturn(screen.model());
            out.add(render("A9 문의(" + s + ")", "/admin/inquiries", noticed(adminGet("/admin/inquiries"), screen)));
        }

        Rendered index = render("미리 보기 목록", "/_dev/preview", get("/_dev/preview"));
        out.add(index);
        fakeData();
        for (Element link : Jsoup.parse(index.body()).select("a[href^=/_dev/preview/]")) {
            String href = link.attr("href");
            String template = href.substring("/_dev/preview/".length(), href.indexOf('?'));
            String scenario = href.substring(href.indexOf("scenario=") + "scenario=".length());
            out.add(render(
                    "미리 보기 " + template + "(" + scenario + ")",
                    "/_dev/preview/**",
                    get("/_dev/preview/" + template).param("scenario", scenario)));
        }
        return out;
    }

    static MockHttpServletRequestBuilder noticed(MockHttpServletRequestBuilder request, AdminSamples.AdminScreen<?> s) {
        return s.notice() == null ? request : request.param("notice", s.notice().name());
    }

    // ── 검사 ──────────────────────────────────────────────────

    @Test
    void 모든_경로와_화면을_그리고_R_1부터_R_7과_W_4와_FS_2를_지킨다() throws Exception {
        List<Rendered> all = renderAll();
        List<String> violations = new ArrayList<>();
        for (Rendered r : all) {
            assertThat(r.status()).as(r.name()).isIn(200, 400, 404, 429, 500);
            switch (r.kind()) {
                case PAGE -> {
                    violations.addAll(RenderedChecks.notImage(r.name(), r.contentType()));
                    violations.addAll(RenderedChecks.page(r.name(), r.body()));
                }
                case IMAGE -> violations.addAll(RenderedChecks.image(r.name(), r.status(), r.contentType(), r.body()));
                case CRAWLER ->
                    violations.addAll(
                            RenderedChecks.crawler(r.name(), r.route(), r.status(), r.contentType(), r.body()));
                case MAIL_HTML -> violations.addAll(RenderedChecks.mail(r.name(), r.body(), site.baseUrl()));
                case MAIL_TEXT -> violations.addAll(RenderedChecks.text(r.name(), r.body()));
            }
            violations.addAll(RenderedChecks.modelTypes(r.name(), r.model()));
        }
        assertThat(violations).isEmpty();
    }

    /** R-9: 모든 웹 경로·화면과 메일 미리 보기에서 아카이브 링크 문구와 주소가 맞고, 표의 문구로 된 링크가 그려진 화면 어딘가에 있다. */
    @Test
    void R_9_아카이브_링크의_문구와_주소가_맞는다() throws Exception {
        List<String> violations = new ArrayList<>();
        Set<String> tableLabels = new TreeSet<>();
        for (Rendered r : renderAll()) {
            switch (r.kind()) {
                case PAGE, MAIL_HTML -> {
                    violations.addAll(RenderedChecks.archiveLinks(r.name(), r.body(), site.baseUrl()));
                    for (Element a : Jsoup.parse(r.body()).select("a[href]")) {
                        tableLabels.add(RenderedChecks.linkLabel(a));
                    }
                }
                case MAIL_TEXT -> violations.addAll(RenderedChecks.archiveText(r.name(), r.body(), site.baseUrl()));
                case IMAGE, CRAWLER -> {}
            }
        }
        assertThat(violations).isEmpty();
        assertThat(tableLabels)
                .as("[R-9] 표의 문구로 된 링크가 그려진 화면에 없습니다. 문구가 바뀌었으면 표를 04 §8.3과 같게 고치세요."
                        + " (design/06-code-rules.md R-9)")
                .containsAll(RenderedChecks.ARCHIVE_LINK_TABLE.keySet());
    }

    /** FE-061 (DEC-60): 분류 타일은 W13 목록과 W10 비슷한 저장소에만 있고 메일·관리 화면·W10 머리를 비롯한 다른 자리에는 없다. */
    @Test
    void 분류_타일은_목록과_비슷한_저장소에만_있다() throws Exception {
        List<Rendered> all = renderAll();
        assertThat(all).extracting(Rendered::kind).as("메일도 그려 본다").contains(Kind.MAIL_HTML);
        assertThat(all)
                .extracting(Rendered::route)
                .as("관리 화면도 그려 본다")
                .contains("/admin", "/admin/runs", "/admin/repos");
        int tiles = 0;
        for (Rendered r : all) {
            if (r.kind() == Kind.IMAGE || r.kind() == Kind.CRAWLER) {
                continue;
            }
            Document doc = Jsoup.parse(r.body());
            tiles += doc.select(".tile").size();
            assertThat(
                            doc.select(
                                    "[class*=tile]:not(.repo-list .tile, .repo-list .tile *, .similar-list .tile, .similar-list .tile *)"))
                    .as(r.name())
                    .isEmpty();
        }
        assertThat(tiles).isPositive();
    }

    /** R-10: 모든 웹 경로·화면과 메일 미리 보기 HTML에 src 없는 script와 on… 속성이 없다. */
    @Test
    void R_10_src_없는_script와_on_속성이_없다() throws Exception {
        List<String> violations = new ArrayList<>();
        for (Rendered r : renderAll()) {
            if (r.kind() == Kind.PAGE || r.kind() == Kind.MAIL_HTML) {
                violations.addAll(RenderedChecks.escaped(r.name(), r.body()));
            }
        }
        assertThat(violations).isEmpty();
    }

    static final String SHARE_TAGS =
            "link[rel=canonical], meta[property^=og:], meta[name^=twitter:]," + " meta[name=naver-site-verification]";

    static String content(Document doc, String selector) {
        return doc.select("head > " + selector).attr("content");
    }

    /** FE-068 (F-065): 모든 공개 화면에 링크 미리 보기 태그가 하나씩 있고 값이 meta와 같다. 관리 화면에는 하나도 없다. */
    @Test
    void 공개_화면에만_링크_미리_보기_태그가_있다() throws Exception {
        Set<String> publicViews = new TreeSet<>();
        Set<Boolean> canonicals = new TreeSet<>();
        int adminPages = 0;
        for (Rendered r : renderAll()) {
            if (r.kind() != Kind.PAGE || r.view() == null) {
                continue;
            }
            Document doc = Jsoup.parse(r.body());
            if (r.view().startsWith("admin/")) {
                adminPages++;
                assertThat(doc.select(SHARE_TAGS)).as(r.name()).isEmpty();
                continue;
            }
            if (!r.view().startsWith("pages/") && !r.view().startsWith("error/")) {
                continue;
            }
            publicViews.add(r.view());
            PageMeta meta = (PageMeta) r.model().get("meta");
            for (String tag : List.of(
                    "meta[property=og:type]",
                    "meta[property=og:site_name]",
                    "meta[property=og:locale]",
                    "meta[property=og:title]",
                    "meta[property=og:description]",
                    "meta[property=og:image]",
                    "meta[property=og:image:width]",
                    "meta[property=og:image:height]",
                    "meta[property=og:image:alt]",
                    "meta[name=twitter:card]",
                    "meta[name=description]")) {
                assertThat(doc.select(tag)).as(r.name() + " " + tag).hasSize(1);
                assertThat(content(doc, tag)).as(r.name() + " " + tag).isNotBlank();
            }
            assertThat(content(doc, "meta[property=og:title]")).as(r.name()).isEqualTo(meta.shareTitle());
            assertThat(content(doc, "meta[property=og:description]"))
                    .as(r.name())
                    .isEqualTo(meta.description())
                    .isEqualTo(content(doc, "meta[name=description]"));
            String image = content(doc, "meta[property=og:image]");
            assertThat(image).as(r.name()).startsWith(site.baseUrl() + "/");
            assertThat(TemplateRules.STATIC.resolve(
                            image.substring(site.baseUrl().length() + 1)))
                    .as(r.name())
                    .isRegularFile();
            List<String> address = meta.canonicalUrl() == null ? List.of() : List.of(meta.canonicalUrl());
            canonicals.add(address.isEmpty());
            assertThat(doc.select("link[rel=canonical]").eachAttr("href"))
                    .as(r.name())
                    .isEqualTo(address);
            assertThat(doc.select("meta[property=og:url]").eachAttr("content"))
                    .as(r.name())
                    .isEqualTo(address);
        }
        assertThat(adminPages).isPositive();
        assertThat(canonicals).as("기준 주소가 있는 화면과 없는 화면을 모두 본다").containsExactly(false, true);
        for (String folder : List.of("pages", "error")) {
            try (Stream<Path> files = Files.list(TEMPLATES.resolve(folder))) {
                assertThat(publicViews)
                        .containsAll(files.map(p -> folder + "/"
                                        + p.getFileName().toString().replace(".html", ""))
                                .toList());
            }
        }
    }

    /** FE-068: 인증·수신 거부 주소의 토큰이 {@code <head>}에 실리지 않는다. */
    @Test
    void 인증과_수신_거부_화면의_head에_토큰이_없다() throws Exception {
        String token = "secret-token-7f3a";
        Map<String, MockHttpServletRequestBuilder> requests = new LinkedHashMap<>();
        requests.put("pages/verify", get("/subscribe/verify?token=" + token));
        requests.put("pages/verify-done", post("/subscribe/verify").param("token", token));
        requests.put("pages/unsubscribe", get("/unsubscribe?token=" + token));
        for (var request : requests.entrySet()) {
            assertTokenFreeHead(request.getKey(), request.getValue(), token);
        }
        given(subscriptions.checkVerification(any())).willReturn(VerificationCheck.INVALID);
        given(subscriptions.hasSubscriberFor(any())).willReturn(false);
        assertTokenFreeHead("pages/verify-expired", get("/subscribe/verify?token=" + token), token);
        assertTokenFreeHead("pages/unsubscribe-done", get("/unsubscribe?token=" + token), token);
    }

    void assertTokenFreeHead(String view, MockHttpServletRequestBuilder request, String token) throws Exception {
        Rendered r = render(view, "", request);
        assertThat(r.view()).isEqualTo(view);
        Document doc = Jsoup.parse(r.body());
        assertThat(doc.select("head > meta[property=og:title]")).as(view).hasSize(1);
        assertThat(doc.head().outerHtml()).as(view).doesNotContain(token);
    }

    /** R-11: 공개 웹 화면(POST 응답·오류 화면 포함)의 꼬리말이 1개이고 W1과 같으며, 그 화면들이 pages/·error/ 템플릿을 모두 덮는다. */
    @Test
    void R_11_공개_화면의_꼬리말이_W1과_같다() throws Exception {
        List<Rendered> publicPages = renderAll().stream()
                .filter(r -> r.kind() == Kind.PAGE)
                .filter(r -> {
                    String path = r.route().replaceFirst("^POST ", "");
                    return !path.startsWith("/admin") && !path.startsWith("/_dev/preview");
                })
                .toList();
        Rendered home = publicPages.stream()
                .filter(r -> r.route().equals("/"))
                .findFirst()
                .orElseThrow();
        List<String> violations = new ArrayList<>(RenderedChecks.footerLinks(home.name(), home.body()));
        String expected = RenderedChecks.footerHtml(home.body());
        Set<String> views = new TreeSet<>();
        for (Rendered r : publicPages) {
            violations.addAll(RenderedChecks.footer(r.name(), r.body(), expected));
            if (r.view() != null) {
                views.add(r.view());
            }
        }
        assertThat(violations).isEmpty();
        Set<String> templates = new TreeSet<>();
        for (String folder : List.of("pages", "error")) {
            try (Stream<Path> files = Files.list(TEMPLATES.resolve(folder))) {
                files.map(p -> folder + "/" + p.getFileName().toString().replace(".html", ""))
                        .forEach(templates::add);
            }
        }
        assertThat(views)
                .as("[R-11] 공개 경로로 그리지 않는 pages/·error/ 템플릿이 있습니다. 그 화면의 경로를 이 테스트에서 그리세요."
                        + " (design/06-code-rules.md R-11)")
                .containsAll(templates);
    }

    /** R-12: 모든 화면과 메일 미리 보기의 보이는 글자가 "저장소"다. 빈 화면이나 그리지 못한 메뉴로 통과하지 않게 글자가 있는지도 본다. */
    @Test
    void R_12_보이는_글자에_레포가_없다() throws Exception {
        List<String> violations = new ArrayList<>();
        for (Rendered r : renderAll()) {
            switch (r.kind()) {
                case PAGE, MAIL_HTML -> {
                    violations.addAll(RenderedChecks.wording(r.name(), r.body()));
                    String text = Jsoup.parse(r.body()).body().text();
                    assertThat(text).as(r.name()).isNotBlank();
                    if (r.kind() == Kind.PAGE && !r.route().startsWith("/_dev/preview")) {
                        assertThat(text).as("%s의 머리·꼬리말", r.name()).contains("저장소");
                    }
                }
                case MAIL_TEXT -> {
                    violations.addAll(RenderedChecks.wordingText(r.name(), r.body()));
                    assertThat(r.body()).as(r.name()).isNotBlank();
                }
                case IMAGE, CRAWLER -> {}
            }
        }
        for (AdminNotice notice : AdminNotice.values()) {
            violations.addAll(RenderedChecks.wordingText("AdminNotice." + notice, notice.label()));
        }
        for (AlertType type : AlertType.values()) {
            violations.addAll(RenderedChecks.wordingText("AlertType." + type, type.label()));
        }
        assertThat(violations).isEmpty();
    }

    @Test
    void 운영_컨트롤러의_GET_경로를_빠짐없이_그린다() throws Exception {
        Set<String> rendered = new TreeSet<>();
        for (Rendered r : renderAll()) {
            if (!r.route().startsWith("POST ")) {
                rendered.add(r.route());
            }
        }
        assertThat(rendered).isEqualTo(new TreeSet<>(ROUTES.keySet()));
        assertThat(new TreeSet<>(productionGetRoutes())).isEqualTo(new TreeSet<>(ROUTES.keySet()));
    }

    @Test
    void pages_error_admin의_모든_화면_템플릿을_그린다() throws Exception {
        Set<String> views = new TreeSet<>();
        for (Rendered r : renderAll()) {
            if (r.view() != null && r.kind() == Kind.PAGE) {
                views.add(r.view());
            }
        }
        Set<String> templates = new TreeSet<>();
        for (String folder : List.of("pages", "error", "admin")) {
            try (Stream<Path> files = Files.list(TEMPLATES.resolve(folder))) {
                files.map(p -> folder + "/" + p.getFileName().toString().replace(".html", ""))
                        .filter(t -> !t.equals("admin/fragments"))
                        .forEach(templates::add);
            }
        }
        assertThat(views).containsAll(templates);
    }

    /** R-8: 그린 페이지의 내부 링크({@code a[href]}, {@code form[action]})를 같은 가짜 데이터로 부르면 404가 아니다. */
    @Test
    void R_8_내부_링크가_404가_아니다() throws Exception {
        Map<String, String> links = new LinkedHashMap<>();
        for (Rendered r : renderAll()) {
            if (r.kind() != Kind.PAGE) {
                continue;
            }
            Document doc = Jsoup.parse(r.body());
            for (Element a : doc.select("a[href^=/]")) {
                links.putIfAbsent("GET " + a.attr("href").replaceFirst("#.*", ""), r.name());
            }
            for (Element form : doc.select("form[action^=/]")) {
                StringBuilder key = new StringBuilder(
                        form.attr("method").toUpperCase(Locale.ROOT).equals("POST") ? "POST " : "GET ");
                key.append(form.attr("action"));
                String sep = "?";
                for (Element hidden : form.select("input[type=hidden]")) {
                    key.append(sep).append(hidden.attr("name")).append('=').append(hidden.attr("value"));
                    sep = "&";
                }
                links.putIfAbsent(key.toString(), r.name());
            }
        }
        fakeData();
        assertThat(links).isNotEmpty();
        List<String> violations = new ArrayList<>();
        for (var link : links.entrySet()) {
            int status = call(link.getKey());
            if (status == 404) {
                violations.add(RenderedChecks.message(
                        "R-8",
                        link.getValue(),
                        "내부 링크 " + link.getKey() + "가 404입니다",
                        "있는 경로로 링크하거나 서버가 주는 주소(url 값)를 쓰세요"));
            }
        }
        assertThat(violations).isEmpty();
    }

    int call(String link) throws Exception {
        boolean isPost = link.startsWith("POST ");
        String url = link.substring(link.indexOf(' ') + 1);
        if (url.startsWith("//")) {
            return 0;
        }
        String path = url.contains("?") ? url.substring(0, url.indexOf('?')) : url;
        MockHttpServletRequestBuilder request = path.startsWith("/admin")
                ? (isPost ? adminPost(path) : adminGet(path))
                : (isPost ? post(path) : get(path));
        if (url.contains("?")) {
            for (String pair : Pattern.compile("&")
                    .splitAsStream(url.substring(url.indexOf('?') + 1))
                    .toList()) {
                int eq = pair.indexOf('=');
                request.param(
                        decode(eq < 0 ? pair : pair.substring(0, eq)), eq < 0 ? "" : decode(pair.substring(eq + 1)));
            }
        }
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    static String decode(String s) {
        return URLDecoder.decode(s, StandardCharsets.UTF_8);
    }

    /** 운영 컨트롤러(테스트 클래스가 아닌 것)의 GET으로 부를 수 있는 매핑 경로. */
    Set<String> productionGetRoutes() throws URISyntaxException {
        Set<String> routes = new LinkedHashSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> e :
                mappings.getHandlerMethods().entrySet()) {
            Class<?> type = e.getValue().getBeanType();
            String location = type.getProtectionDomain()
                    .getCodeSource()
                    .getLocation()
                    .toURI()
                    .getPath();
            if (location.contains("/test/")) {
                continue;
            }
            var methods = e.getKey().getMethodsCondition().getMethods();
            if (methods.isEmpty() || methods.contains(RequestMethod.GET)) {
                routes.addAll(e.getKey().getPatternValues());
            }
        }
        return routes;
    }

    /** 검사마다 일부러 어긴 예시가 그 규칙의 메시지로 실패한다 (06 §6-3). */
    @Nested
    class 어긴_예시 {

        static final String OK_HEAD =
                "<!DOCTYPE html><html lang=\"ko\"><head><title>제목</title><link rel=\"stylesheet\" href=\"/site.css\"></head>";

        static List<String> page(String body) {
            return RenderedChecks.page("pages/example", OK_HEAD + "<body>" + body + "</body></html>");
        }

        static void failsWith(List<String> violations, String id) {
            assertThat(violations)
                    .isNotEmpty()
                    .allSatisfy(v -> assertThat(v)
                            .startsWith("[" + id + "] pages/example: ")
                            .endsWith("(design/06-code-rules.md " + id + ")"));
        }

        @Test
        void 지키는_예시는_통과한다() {
            assertThat(page("<h1>제목</h1><label for=\"e\">메일</label><input id=\"e\" name=\"email\">"
                            + "<label><input type=\"checkbox\" name=\"c\"></label><img src=\"/a.png\" alt=\"\">"
                            + "<svg aria-hidden=\"true\"></svg><input type=\"hidden\" name=\"t\" value=\"1\">"))
                    .isEmpty();
        }

        @Test
        void 그림_경로는_200_image_png나_jpeg_본문이_있으면_통과한다() {
            assertThat(RenderedChecks.image("pages/example", 200, "image/png", "x"))
                    .isEmpty();
            assertThat(RenderedChecks.image("pages/example", 200, "image/jpeg", "x"))
                    .isEmpty();
            assertThat(RenderedChecks.notImage("pages/example", "text/html;charset=UTF-8"))
                    .isEmpty();
        }

        @Test
        void 그림_경로로_적었는데_HTML을_주면_실패한다() {
            failsWith(
                    RenderedChecks.image("pages/example", 200, "text/html;charset=UTF-8", "<h1>x</h1>"),
                    RenderedChecks.IMAGE_RULE);
            failsWith(RenderedChecks.image("pages/example", 404, "image/png", "x"), RenderedChecks.IMAGE_RULE);
            failsWith(RenderedChecks.image("pages/example", 200, "image/png", ""), RenderedChecks.IMAGE_RULE);
            failsWith(RenderedChecks.image("pages/example", 200, "image/gif", "x"), RenderedChecks.IMAGE_RULE);
        }

        @Test
        void HTML_경로로_적었는데_그림을_주면_실패한다() {
            failsWith(RenderedChecks.notImage("pages/example", "image/png"), RenderedChecks.IMAGE_RULE);
        }

        @Test
        void 검색_로봇_경로는_200_표의_종류_본문이_있으면_통과한다() {
            assertThat(RenderedChecks.crawler(
                            "pages/example", "/sitemap.xml", 200, "application/xml;charset=UTF-8", "<urlset/>"))
                    .isEmpty();
            assertThat(RenderedChecks.crawler(
                            "pages/example", "/robots.txt", 200, "text/plain;charset=UTF-8", "User-agent: *"))
                    .isEmpty();
        }

        @Test
        void 검색_로봇_경로의_상태나_종류나_본문이_틀리면_실패한다() {
            String xml = "application/xml;charset=UTF-8";
            for (List<String> violations : List.of(
                    RenderedChecks.crawler("pages/example", "/sitemap.xml", 404, xml, "<urlset/>"),
                    RenderedChecks.crawler("pages/example", "/sitemap.xml", 200, "text/html;charset=UTF-8", "<p/>"),
                    RenderedChecks.crawler("pages/example", "/sitemap.xml", 200, "application/xml", "<urlset/>"),
                    RenderedChecks.crawler("pages/example", "/robots.txt", 200, xml, "<urlset/>"),
                    RenderedChecks.crawler("pages/example", "/sitemap.xml", 200, xml, ""),
                    RenderedChecks.crawler("pages/example", "/sitemap.xml", 200, xml, "<loc>a&b</loc>"))) {
                failsWith(violations, RenderedChecks.IMAGE_RULE);
                assertThat(violations).hasSize(1);
            }
        }

        @Test
        void R_1() {
            failsWith(page("<p>제목 없음</p>"), "R-1");
            failsWith(page("<h1>하나</h1><h1>둘</h1>"), "R-1");
        }

        @Test
        void R_2() {
            failsWith(
                    RenderedChecks.page(
                            "pages/example", "<html><head><title>t</title></head><body><h1>x</h1></body></html>"),
                    "R-2");
        }

        @Test
        void R_3() {
            failsWith(
                    RenderedChecks.page(
                            "pages/example",
                            "<html lang=\"ko\"><head><title> </title></head><body><h1>x</h1></body></html>"),
                    "R-3");
        }

        @Test
        void R_4_W_4() {
            failsWith(page("<h1>x</h1><img src=\"/a.png\">"), "R-4");
            failsWith(page("<h1>x</h1><svg></svg>"), "R-4");
            assertThat(page("<h1>x</h1><img src=\"/a.png\">").getFirst()).contains("[W-4]");
        }

        static final String HIDDEN_AXIS = "<g aria-hidden=\"true\"><line x1=\"0\"/><text>$1</text></g>";
        static final String NAMED_DAY = "<g role=\"img\" aria-label=\"12/29 · 활성 128명\"><rect/><text>128명</text></g>";

        static List<String> imageGroup(String attributes, String content) {
            return page("<h1>x</h1><svg role=\"group\" " + attributes + ">" + content + "</svg>");
        }

        /** FE-066: 이름 있는 그림을 묶은 svg(06 W-4 그림 묶음)는 통과한다. */
        @Test
        void W_4_그림_묶음은_숨긴_눈금과_이름_있는_그림만_있으면_통과한다() {
            assertThat(imageGroup("aria-label=\"그래프\"", HIDDEN_AXIS + NAMED_DAY + NAMED_DAY))
                    .isEmpty();
        }

        /** FE-066: 06 W-4 그림 묶음의 어긴 예시 ①~⑥. */
        @ParameterizedTest(name = "{0}")
        @MethodSource("brokenImageGroups")
        void W_4_그림_묶음의_조건을_어기면_실패한다(String why, String attributes, String content) {
            List<String> violations = imageGroup(attributes, content);
            failsWith(violations, "R-4");
            assertThat(violations)
                    .singleElement()
                    .asString()
                    .contains("[W-4] role=\"img\"와 aria-label, 또는 aria-hidden=\"true\"를 다세요. 그림이 여럿이면 role=\"group\"과"
                            + " aria-label을 달고, 안의 요소는 모두 이름 있는 role=\"img\"나 aria-hidden=\"true\" 안에 두세요.");
        }

        static Stream<Arguments> brokenImageGroups() {
            String named = "aria-label=\"그래프\"";
            return Stream.of(
                    Arguments.of("① 묶음 이름이 없음", "", HIDDEN_AXIS + NAMED_DAY),
                    Arguments.of("② 묶음 이름이 공백뿐", "aria-label=\"  \"", HIDDEN_AXIS + NAMED_DAY),
                    Arguments.of("③ 그림이 하나도 없음", named, HIDDEN_AXIS),
                    Arguments.of("④ 그림이 숨긴 g 안에만 있음", named, "<g aria-hidden=\"true\">" + NAMED_DAY + "</g>"),
                    Arguments.of("⑤ 이름 없는 그림이 섞임", named, NAMED_DAY + "<g role=\"img\"><rect/></g>"),
                    Arguments.of("⑥ 숨기지 않은 도형이 따로 있음", named, NAMED_DAY + "<rect/>"));
        }

        @Test
        void R_5() {
            failsWith(page("<h1>x</h1><input id=\"subscribe-email\" name=\"email\">"), "R-5");
            failsWith(page("<h1>x</h1><select name=\"s\"></select>"), "R-5");
        }

        @Test
        void R_6() {
            failsWith(page("<h1>x</h1><img src=\"https://cdn.example.com/a.png\" alt=\"\">"), "R-6");
            failsWith(page("<h1>x</h1><script src=\"//cdn.example.com/a.js\"></script>"), "R-6");
            failsWith(page("<h1>x</h1><iframe src=\"https://example.com\" title=\"x\"></iframe>"), "R-6");
        }

        /** FE-068: {@code link[rel=canonical]}만 풀린다. 다른 link는 rel에 canonical이 섞여 있어도 바깥 주소면 실패한다. */
        @Test
        void R_6_canonical만_바깥_주소여도_된다() {
            assertThat(page("<h1>x</h1><link rel=\"canonical\" href=\"https://gitjoop.test/archive\">"))
                    .isEmpty();
            for (String rel : List.of("stylesheet", "icon", "preload", "manifest", "canonical stylesheet")) {
                failsWith(page("<h1>x</h1><link rel=\"" + rel + "\" href=\"https://cdn.example.com/a.css\">"), "R-6");
            }
            failsWith(page("<h1>x</h1><link href=\"//cdn.example.com/a.css\">"), "R-6");
            failsWith(
                    page("<h1>x</h1><link rel=\"canonical\" href=\"https://gitjoop.test/\">"
                            + "<link rel=\"stylesheet\" href=\"https://cdn.example.com/a.css\">"),
                    "R-6");
        }

        /** FE-029: 없는 자리 이름, 지운 옛 파일, 웹 <img>의 PNG는 실패하고 있는 SVG·파비콘 PNG는 통과한다(06 W-5 ②③). */
        @Test
        void W_5() {
            failsWith(page("<h1>x</h1><img src=\"/brand/svg/mole-13-x.svg\" alt=\"\">"), "W-5");
            failsWith(page("<h1>x</h1><img src=\"/brand/svg/mole-face-happy.svg\" alt=\"\">"), "W-5");
            failsWith(page("<h1>x</h1><img src=\"/brand/png/mole-02-excited.png\" alt=\"\">"), "W-5");
            failsWith(page("<h1>x</h1><link rel=\"icon\" href=\"/brand/png/favicon-64.png\">"), "W-5");
            assertThat(page("<h1>x</h1><img src=\"/brand/png/mole-02-excited.png\" alt=\"\">"))
                    .allSatisfy(v -> assertThat(v).contains("[W-5]", "브랜드 그림 주소는 fragments/mascot.html"));
            failsWith(
                    RenderedChecks.mail(
                            "pages/example",
                            "<!DOCTYPE html><html lang=\"ko\"><head><title>t</title></head><body><img src=\"" + ORIGIN
                                    + "/brand/png/mole-13-x-80.png\" alt=\"x\"></body></html>",
                            ORIGIN),
                    "W-5");
            assertThat(page("<h1>x</h1><img src=\"/brand/svg/mole-02-excited.svg\" alt=\"\">"
                            + "<img src=\"/brand/svg/logo-horizontal.svg\" alt=\"깃줍\">"
                            + "<link rel=\"icon\" href=\"/brand/png/favicon-16.png\">"))
                    .isEmpty();
            assertThat(RenderedChecks.mail(
                            "pages/example",
                            "<!DOCTYPE html><html lang=\"ko\"><head><title>t</title></head><body><img src=\"" + ORIGIN
                                    + "/brand/png/mole-02-excited-80.png\" alt=\"x\"></body></html>",
                            ORIGIN))
                    .isEmpty();
        }

        /** FE-037: {@code <source srcset>}의 후보도 모두 본다. 없는 파일·PNG는 실패하고 있는 SVG는 통과한다(06 W-5 ②③). */
        @Test
        void W_5_source_srcset() {
            String img = "<img src=\"/brand/svg/scene-strip-mobile.svg\" alt=\"\"></picture>";
            failsWith(page("<h1>x</h1><picture><source srcset=\"/brand/svg/scene-strip-tablet.svg\">" + img), "W-5");
            failsWith(page("<h1>x</h1><picture><source srcset=\"/brand/png/scene-mail-basic.png\">" + img), "W-5");
            failsWith(
                    page("<h1>x</h1><picture><source srcset=\"/brand/svg/scene-strip-desktop.svg 1x,"
                            + " /brand/svg/scene-strip-tablet.svg 2x\">" + img),
                    "W-5");
            assertThat(page("<h1>x</h1><picture><source media=\"(min-width: 40em)\""
                            + " srcset=\"/brand/svg/scene-strip-desktop.svg\">" + img))
                    .isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"null", "Optional[3]", "??greeting_ko??", "${digest.subject}", "[[${site.name}]]"})
        void R_7(String leftover) {
            failsWith(page("<h1>x</h1><p>" + leftover + "</p>"), "R-7");
        }

        @Test
        void R_7_pre_안에서는_null만_보지_않는다() {
            assertThat(page("<h1>x</h1><pre>{ \"reason\": null }</pre>")).isEmpty();
            failsWith(page("<h1>x</h1><pre>{ \"reason\": ${card.reason} }</pre>"), "R-7");
            failsWith(page("<h1>x</h1><pre>Optional[x]</pre>"), "R-7");
        }

        @Test
        void R_7_속성_값() {
            failsWith(page("<h1>x</h1><label>메일<input name=\"e\" value=\"null\"></label>"), "R-7");
        }

        @Test
        void R_8_메시지() {
            assertThat(RenderedChecks.message("R-8", "pages/example", "내부 링크 GET /nowhere가 404입니다", "고치세요"))
                    .isEqualTo("[R-8] pages/example: 내부 링크 GET /nowhere가 404입니다. 고치세요. (design/06-code-rules.md R-8)");
        }

        @Test
        void R_8_없는_경로는_404다() throws Exception {
            assertThat(call("GET /no-such-page")).isEqualTo(404);
            assertThat(call("GET /admin/no-such-page")).isEqualTo(404);
        }

        @Test
        void R_9() {
            failsWith(RenderedChecks.archiveLinks("pages/example", "<a href=\"/archive\">지난 메일 보기</a>", ORIGIN), "R-9");
            failsWith(
                    RenderedChecks.archiveLinks("pages/example", "<a href=\"/archive/dates\">아카이브로</a>", ORIGIN),
                    "R-9");
            failsWith(
                    RenderedChecks.archiveLinks("pages/example", "<a href=\"/archive/dates\">계속 받을래요</a>", ORIGIN),
                    "R-9");
            failsWith(
                    RenderedChecks.archiveText(
                            "pages/example", "지난 메일 모아 보기 → https://example.com/archive", "https://example.com"),
                    "R-9");
            assertThat(RenderedChecks.archiveLinks(
                            "pages/example",
                            "<a href=\"/archive/dates?x=1#y\">지난 메일 보기</a><a href=\"https://example.com/archive\">아카이브로</a>"
                                    + "<a href=\"/archive\">계속 받을래요</a><a href=\"/\">홈으로</a>",
                            "https://example.com"))
                    .isEmpty();
            assertThat(RenderedChecks.archiveText(
                            "pages/example", "지난 메일 모아 보기 → https://example.com/archive/dates", "https://example.com"))
                    .isEmpty();
            assertThat(RenderedChecks.archiveLinks(
                            "pages/example", "<a href=\"/archive\">지난 메일 보기</a>", "https://example.com"))
                    .containsExactly("[R-9] pages/example: 링크 '지난 메일 보기'가 /archive로 갑니다. '지난 메일'·'날짜별 소개'는"
                            + " /archive/dates, '아카이브'는 /archive로 보내세요. (design/06-code-rules.md R-9)");
        }

        @Test
        void R_10() {
            failsWith(
                    RenderedChecks.escaped(
                            "pages/example", OK_HEAD + "<body><p><script>alert(1)</script></p></body></html>"),
                    "R-10");
            failsWith(
                    RenderedChecks.escaped(
                            "pages/example",
                            OK_HEAD + "<body><img src=\"/a.png\" alt=\"\" onerror=\"go()\"></body></html>"),
                    "R-10");
            failsWith(RenderedChecks.escaped("pages/example", "<p><img src=x onerror=gitjoopR10()></p>"), "R-10");
            assertThat(RenderedChecks.escaped("pages/example", "<p><script>alert(1)</script></p>"))
                    .containsExactly("[R-10] pages/example: 바깥 글자가 이스케이프되지 않아 <script>가 생겼습니다. th:text로 내세요."
                            + " (design/06-code-rules.md R-10)");
            assertThat(
                            RenderedChecks.escaped(
                                    "pages/example",
                                    "<p>&lt;script&gt;gitjoop-r10&lt;/script&gt;</p><script src=\"/js/archive.js\" defer></script>"))
                    .isEmpty();
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    "<title>레포 아카이브</title>",
                    "<meta name=\"description\" content=\"오늘 주운 레포\">",
                    "<p>오늘 주운 <b>레포</b> 3개</p>",
                    "<img src=\"/a.png\" alt=\"a/b 레포 이미지\">",
                    "<input name=\"q\" placeholder=\"레포 이름으로 찾기\">",
                    "<nav aria-label=\"레포 메뉴\"></nav>",
                    "<p>모노레포를 쓰는 레포</p>"
                })
        void R_12(String html) {
            failsWith(RenderedChecks.wording("pages/example", html), "R-12");
        }

        @Test
        void R_12_모노레포와_pre_안은_통과하고_메시지는_앞뒤_글을_보인다() {
            assertThat(RenderedChecks.wording(
                            "pages/example",
                            "<title>저장소</title><p>모노레포 도구</p><img src=\"/a.png\" alt=\"모노레포\"><pre>레포: a/b</pre>"))
                    .isEmpty();
            assertThat(RenderedChecks.wordingText("pages/example", "모노레포 도구를 모은 저장소"))
                    .isEmpty();
            assertThat(RenderedChecks.wordingText("pages/example", "오늘 주운 레포 3개"))
                    .containsExactly("[R-12] pages/example: 보이는 글자에 \"레포\"가 있습니다(오늘 주운 레포 3개). \"저장소\"로 쓰세요."
                            + " (design/06-code-rules.md R-12)");
        }

        static final String FOOTER = "<footer class=\"site-footer\"><nav>"
                + "<a href=\"/archive\">저장소 아카이브</a><a href=\"/archive/dates\">날짜별 소개</a>"
                + "<a href=\"/subscribe\">구독하기</a><a href=\"/contact\">문의하기</a><a href=\"/privacy\">개인정보 처리방침</a></nav></footer>";

        static List<String> footer(String body) {
            return RenderedChecks.footer(
                    "pages/example",
                    OK_HEAD + "<body><h1>x</h1>" + body + "</body></html>",
                    RenderedChecks.footerHtml(OK_HEAD + "<body>" + FOOTER + "</body></html>"));
        }

        @Test
        void R_11_W1과_같은_꼬리말_1개는_통과한다() {
            assertThat(footer(FOOTER)).isEmpty();
            assertThat(RenderedChecks.footerLinks("pages/example", FOOTER)).isEmpty();
        }

        @Test
        void R_11_꼬리말_없는_페이지() {
            failsWith(footer(""), "R-11");
            assertThat(footer(""))
                    .containsExactly("[R-11] pages/example: 꼬리말이 첫 화면과 다릅니다(꼬리말 0개). 꼬리말은 fragments/footer 조각을"
                            + " th:replace로 넣으세요. (design/06-code-rules.md R-11)");
        }

        @Test
        void R_11_꼬리말_2개인_페이지() {
            failsWith(footer(FOOTER + FOOTER), "R-11");
            assertThat(footer(FOOTER + FOOTER)).singleElement().asString().contains("(꼬리말 2개)");
        }

        @Test
        void R_11_W1과_링크_하나가_다른_꼬리말() {
            String changed = FOOTER.replace("/privacy", "/privacy-policy");
            failsWith(footer(changed), "R-11");
            assertThat(footer(changed))
                    .singleElement()
                    .asString()
                    .contains("링크 5번째가 '개인정보 처리방침 /privacy-policy', 첫 화면은 '개인정보 처리방침 /privacy'");
            failsWith(RenderedChecks.footerLinks("pages/example", changed), "R-11");
        }

        @Test
        void FS_2() {
            assertThat(RenderedChecks.modelTypes("pages/example", Map.of("repo", Optional.of("entity"))))
                    .singleElement()
                    .satisfies(v -> assertThat(v).startsWith("[FS-2] ").contains("pages/example", "'repo'"));
            assertThat(RenderedChecks.modelTypes(
                            "pages/example", Map.of("digest", samples.digestFull(), "list", List.of("a"), "n", 1)))
                    .isEmpty();
        }
    }
}
