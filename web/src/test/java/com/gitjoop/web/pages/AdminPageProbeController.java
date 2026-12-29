package com.gitjoop.web.pages;

import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRepoListView;
import com.gitjoop.core.view.admin.AdminRepoPageView;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 테스트 전용: FE-006의 관리 화면 템플릿(admin/runs·run·input·settings·confirm)을 05-tickets.md §10.2 가짜 데이터
 * (AdminSamples)로 렌더링한다. 실제 관리 컨트롤러(BE-041)·관리 포트와 상관없이 템플릿만 본다. 경로는 관리 경로({@code /admin})와
 * 겹치지 않는 {@code /_test/admin/…}이라 일반 포트로 열린다.
 *
 * <ul>
 *   <li>{@code env}: 공통 머리의 실행 환경을 바꾼다(시나리오 값 대신). 띠 색 검사용.</li>
 *   <li>{@code notice}: 안내를 바꾼다. {@code none}이면 null.</li>
 *   <li>{@code unchecked}: 메뉴의 확인하지 않은 문의 수를 바꾼다.</li>
 *   <li>AdminSamples에 없는 A2 시나리오: {@code xss}(AI 원본 출력·실패 이유·AI 모델·거절·레포 이름에 HTML), {@code all-buttons}(실행 버튼 둘 다 보임).</li>
 * </ul>
 */
@Controller
class AdminPageProbeController {

    static final String PATH = "/_test/admin/";
    static final String XSS = "<script>alert('x')</script><b>굵게</b>";

    private final AdminSamples samples;

    AdminPageProbeController(SiteView site) {
        this.samples = new AdminSamples(site.baseUrl());
    }

    @GetMapping(PATH + "{page}")
    String page(
            @PathVariable String page,
            @RequestParam String scenario,
            @RequestParam(required = false) RunEnvironment env,
            @RequestParam(required = false) String notice,
            @RequestParam(required = false) String unchecked,
            Model model) {
        AdminSamples.AdminScreen<?> screen = switch (page) {
            case "overview" -> samples.adminOverview(scenario);
            case "runs" -> samples.adminRuns(scenario);
            case "run" -> run(scenario);
            case "input" -> samples.adminInput(scenario);
            case "settings" -> samples.adminSettings(scenario);
            case "confirm" -> samples.adminConfirm(scenario);
            case "repos" -> repos(scenario);
            case "repo" -> repo(scenario);
            case "inquiries" -> samples.adminInquiries(scenario);
            default -> throw new IllegalArgumentException(page);
        };
        model.addAttribute("meta", meta(page));
        AdminHeaderView header = env == null ? screen.admin() : AdminSamples.adminHeader(env);
        model.addAttribute(
                "admin",
                unchecked == null
                        ? header
                        : new AdminHeaderView(
                                header.environment(), header.environmentLabel(), header.production(), unchecked));
        model.addAttribute(
                "notice",
                notice == null ? screen.notice() : notice.equals("none") ? null : AdminNotice.valueOf(notice));
        model.addAttribute(page, screen.model());
        return "admin/" + page;
    }

    /** 관리 화면 meta (02-architecture.md §6.5): noindex, 화면마다 다른 제목. */
    static PageMeta meta(String page) {
        return new PageMeta(page + " · 관리 · 깃줍", page + " · 관리 · 깃줍", null, true, null);
    }

    /** AdminSamples에 없는 A6 시나리오: {@code empty-no-query}(찾지 않았는데 레포가 0개). */
    private AdminSamples.AdminScreen<?> repos(String scenario) {
        if (scenario.equals("empty-no-query")) {
            var base = samples.adminRepos("empty");
            return new AdminSamples.AdminScreen<>(
                    base.admin(), base.notice(), new AdminRepoListView(List.of(), null, "$0.00"));
        }
        return samples.adminRepos(scenario);
    }

    /** AdminSamples에 없는 A7 시나리오: {@code hidden-no-calls}(hidden에서 AI 호출 기록만 비움). */
    private AdminSamples.AdminScreen<?> repo(String scenario) {
        if (scenario.equals("hidden-no-calls")) {
            var base = samples.adminRepo("hidden");
            AdminRepoPageView p = base.model();
            return new AdminSamples.AdminScreen<>(
                    base.admin(),
                    base.notice(),
                    new AdminRepoPageView(
                            p.fullName(),
                            p.githubUrl(),
                            p.publicUrl(),
                            p.remakeUrl(),
                            p.imageLabel(),
                            p.hasImage(),
                            p.imageHidden(),
                            p.imageUrl(),
                            p.imageActionUrl(),
                            p.correction(),
                            p.description(),
                            p.versions(),
                            List.of()));
        }
        return samples.adminRepo(scenario);
    }

    private AdminSamples.AdminScreen<AdminRunDetailView> run(String scenario) {
        return switch (scenario) {
            case "xss" -> {
                var base = samples.adminRun("failed");
                AdminRepoView r = base.model().repos().get(1);
                AdminRepoView evil = new AdminRepoView(
                        r.rank(),
                        r.rankLabel(),
                        "evil/" + XSS,
                        r.githubUrl(),
                        r.anchorId(),
                        r.kindLabel(),
                        r.volumeLabel(),
                        r.skipLabel(),
                        r.shortReasonLabel(),
                        "detail " + XSS,
                        r.analysisStatus(),
                        "raw " + XSS,
                        "fail " + XSS,
                        "model " + XSS,
                        "refusal " + XSS,
                        r.cost(),
                        r.analyzedAtLabel(),
                        r.inputUrl(),
                        r.reanalyzeUrl(),
                        r.reanalyzable());
                AdminRunDetailView d = base.model();
                yield new AdminSamples.AdminScreen<>(
                        base.admin(),
                        base.notice(),
                        new AdminRunDetailView(
                                d.summary(),
                                d.exists(),
                                List.of(evil),
                                d.mailUrl(),
                                d.previewResendable(),
                                d.batchRunnable()));
            }
            case "all-buttons" -> {
                var base = samples.adminRun("failed");
                AdminRunDetailView d = base.model();
                yield new AdminSamples.AdminScreen<>(
                        base.admin(),
                        base.notice(),
                        new AdminRunDetailView(d.summary(), d.exists(), d.repos(), d.mailUrl(), true, true));
            }
            default -> samples.adminRun(scenario);
        };
    }
}
