package com.gitjoop.web.admin;

import com.gitjoop.core.admin.AdminRepoImageService;
import com.gitjoop.core.admin.AdminRepoQuery;
import com.gitjoop.core.port.RepoDescriptionPort;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.port.RepoInfoRefreshPort;
import com.gitjoop.core.repoimage.ServedRepoImage;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRepoPageView;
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
    private final RepoInfoRefreshPort repoInfo;
    private final RepoDescriptionPort descriptions;
    private final AdminPages pages;

    AdminRepoController(
            AdminRepoQuery query,
            AdminRepoImageService images,
            RepoInfoRefreshPort repoInfo,
            RepoDescriptionPort descriptions,
            SiteView site) {
        this.query = query;
        this.images = images;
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
        AdminRepoPageView repo = query.repoPage(owner, name).orElseThrow(AdminRepoController::notFound);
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
