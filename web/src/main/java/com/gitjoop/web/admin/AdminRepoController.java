package com.gitjoop.web.admin;

import com.gitjoop.core.admin.AdminRepoCorrectionService;
import com.gitjoop.core.admin.AdminRepoImageService;
import com.gitjoop.core.admin.AdminRepoQuery;
import com.gitjoop.core.admin.CorrectionResult;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.port.RepoDescriptionPort;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.port.RepoInfoRefreshPort;
import com.gitjoop.core.repoimage.ServedRepoImage;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRepoPageView;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;

@Controller
class AdminRepoController {

    private static final String REPOS = "/admin/repos";

    private final AdminRepoQuery query;
    private final AdminRepoImageService images;
    private final AdminRepoCorrectionService corrections;
    private final RepoInfoRefreshPort repoInfo;
    private final RepoDescriptionPort descriptions;
    private final AdminPages pages;

    AdminRepoController(
            AdminRepoQuery query,
            AdminRepoImageService images,
            AdminRepoCorrectionService corrections,
            RepoInfoRefreshPort repoInfo,
            RepoDescriptionPort descriptions,
            SiteView site) {
        this.query = query;
        this.images = images;
        this.corrections = corrections;
        this.repoInfo = repoInfo;
        this.descriptions = descriptions;
        this.pages = new AdminPages(site);
    }

    @GetMapping(REPOS)
    ModelAndView repos(@RequestParam(name = "q", required = false) @Nullable String q) {
        return new ModelAndView(AdminPages.REPOS)
                .addObject("repos", query.repoList(q))
                .addObject("meta", pages.repos());
    }

    @GetMapping(REPOS + "/{owner}/{name}")
    ModelAndView repo(@PathVariable("owner") String owner, @PathVariable("name") String name) {
        return page(query.repoPage(owner, name).orElseThrow(AdminRepoController::notFound));
    }

    private ModelAndView page(AdminRepoPageView repo) {
        return new ModelAndView(AdminPages.REPO).addObject("repo", repo).addObject("meta", pages.repo(repo.fullName()));
    }

    @GetMapping(REPOS + "/{owner}/{name}/image")
    ResponseEntity<byte[]> image(@PathVariable("owner") String owner, @PathVariable("name") String name) {
        ServedRepoImage image = images.image(owner + "/" + name).orElseThrow(AdminRepoController::notFound);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(image.contentType()))
                .body(image.bytes());
    }

    @PostMapping("/admin/repo-info/refresh")
    ModelAndView refreshRepoInfo() {
        return redirect(REPOS, AdminNotice.from(repoInfo.refreshRepoInfoNow()));
    }

    @PostMapping("/admin/repo-descriptions/run")
    ModelAndView runRepoDescriptions() {
        return redirect(REPOS, AdminNotice.from(descriptions.runRepoDescriptionsNow()));
    }

    @PostMapping(REPOS + "/{owner}/{name}/description")
    ModelAndView regenerateDescription(@PathVariable("owner") String owner, @PathVariable("name") String name) {
        String fullName = query.archivedFullName(owner, name).orElseThrow(AdminRepoController::notFound);
        RepoDescriptionRegenerateResult result = descriptions.regenerateDescription(fullName);
        if (result == RepoDescriptionRegenerateResult.NOT_FOUND) {
            throw notFound();
        }
        return redirect(REPOS + "/" + fullName, AdminNotice.from(result));
    }

    @PostMapping(REPOS + "/{owner}/{name}/image")
    ModelAndView setImageHidden(
            @PathVariable("owner") String owner,
            @PathVariable("name") String name,
            @RequestParam(name = "hidden", required = false) @Nullable String hidden) {
        boolean hide = parseHidden(hidden);
        String fullName = query.archivedFullName(owner, name).orElseThrow(AdminRepoController::notFound);
        AdminNotice notice = images.setHidden(fullName, hide).orElseThrow(AdminRepoController::notFound);
        return redirect(REPOS + "/" + fullName, notice);
    }

    @PostMapping(REPOS + "/{owner}/{name}/correction")
    ModelAndView correct(
            @PathVariable("owner") String owner,
            @PathVariable("name") String name,
            @RequestParam(name = "category", required = false) @Nullable String category,
            @RequestParam(name = "summary", defaultValue = "") String summary) {
        DescriptionCategory chosen = parseCategory(category);
        String fullName = query.archivedFullName(owner, name).orElseThrow(AdminRepoController::notFound);
        CorrectionResult result = corrections.save(fullName, chosen, summary);
        return switch (result) {
            case SAVED -> redirect(REPOS + "/" + fullName, AdminNotice.CORRECTION_SAVED);
            case NO_DESCRIPTION -> redirect(REPOS + "/" + fullName, AdminNotice.CORRECTION_NO_DESCRIPTION);
            case SUMMARY_BLANK, SUMMARY_TOO_LONG -> {
                ModelAndView rejected = page(query.rejectedPage(owner, name, chosen, summary, result)
                        .orElseThrow(AdminRepoController::notFound));
                rejected.setStatus(HttpStatus.BAD_REQUEST);
                yield rejected;
            }
        };
    }

    @PostMapping(REPOS + "/{owner}/{name}/correction/reset")
    ModelAndView resetCorrection(@PathVariable("owner") String owner, @PathVariable("name") String name) {
        String fullName = query.archivedFullName(owner, name).orElseThrow(AdminRepoController::notFound);
        AdminNotice notice =
                corrections.reset(fullName) ? AdminNotice.CORRECTION_RESET : AdminNotice.CORRECTION_NO_DESCRIPTION;
        return redirect(REPOS + "/" + fullName, notice);
    }

    private static DescriptionCategory parseCategory(@Nullable String value) {
        return Arrays.stream(DescriptionCategory.values())
                .filter(c -> c.name().equals(value))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
    }

    private static boolean parseHidden(@Nullable String value) {
        if ("true".equals(value)) {
            return true;
        }
        if ("false".equals(value)) {
            return false;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private static ModelAndView redirect(String path, AdminNotice notice) {
        RedirectView view = new RedirectView(path + "?notice=" + notice.name(), true);
        view.setStatusCode(HttpStatus.SEE_OTHER);
        view.setExposeModelAttributes(false);
        return new ModelAndView(view);
    }
}
