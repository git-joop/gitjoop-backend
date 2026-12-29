package com.gitjoop.web.admin;

import com.gitjoop.core.admin.AdminOverviewQuery;
import com.gitjoop.core.admin.AdminQueryService;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.port.AdminBatchPort;
import com.gitjoop.core.port.PreviewResendResult;
import com.gitjoop.core.port.ReanalyzeResult;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.mail.send.DailyMailService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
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
class AdminController {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private static final String CONFIRMED = "yes";

    private final AdminQueryService admin;
    private final AdminOverviewQuery overview;
    private final AdminBatchPort batch;
    private final DailyMailService mail;
    private final AdminPages pages;

    AdminController(
            AdminQueryService admin,
            AdminOverviewQuery overview,
            AdminBatchPort batch,
            DailyMailService mail,
            SiteView site) {
        this.admin = admin;
        this.overview = overview;
        this.batch = batch;
        this.mail = mail;
        this.pages = new AdminPages(site);
    }

    @GetMapping("/admin")
    ModelAndView overview() {
        return new ModelAndView(AdminPages.OVERVIEW)
                .addObject("overview", overview.overview())
                .addObject("meta", pages.overview());
    }

    @GetMapping("/admin/runs")
    ModelAndView runs() {
        return new ModelAndView(AdminPages.RUNS)
                .addObject("runs", admin.runList(batch.runningDates()))
                .addObject("meta", pages.runs());
    }

    @GetMapping("/admin/runs/{date}")
    ModelAndView run(@PathVariable("date") String date) {
        AdminRunDetailView run = admin.runDetail(pathDate(date), batch.runningDates());
        return new ModelAndView(AdminPages.RUN)
                .addObject("run", run)
                .addObject("meta", pages.run(run.summary().dateLabel()));
    }

    @GetMapping("/admin/runs/{date}/mail")
    ResponseEntity<String> mail(@PathVariable("date") String date) {
        String html = admin.mailDigest(pathDate(date))
                .map(digest -> mail.composePreview(digest).html())
                .orElseThrow(AdminController::notFound);
        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(html);
    }

    @GetMapping("/admin/runs/{date}/repos/{owner}/{name}/input")
    ModelAndView input(
            @PathVariable("date") String date, @PathVariable("owner") String owner, @PathVariable("name") String name) {
        LocalDate day = pathDate(date);
        String fullName = owner + "/" + name;
        return admin.inputView(day, fullName, batch.analysisInput(day, fullName))
                .map(input -> new ModelAndView(AdminPages.INPUT)
                        .addObject("input", input)
                        .addObject("meta", pages.input()))
                .orElseThrow(AdminController::notFound);
    }

    @GetMapping("/admin/settings")
    ModelAndView settings() {
        return new ModelAndView(AdminPages.SETTINGS)
                .addObject("settings", admin.settings())
                .addObject("meta", pages.settings());
    }

    @PostMapping("/admin/batch")
    ModelAndView startBatch(
            @RequestParam(name = "date", required = false) String date,
            @RequestParam(name = "confirm", required = false) String confirm) {
        LocalDate day = parse(date).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        if (admin.batchNeedsConfirmation() && !CONFIRMED.equals(confirm)) {
            return new ModelAndView(AdminPages.CONFIRM)
                    .addObject("confirm", admin.confirm(day))
                    .addObject("meta", pages.confirm());
        }
        return redirect(day, AdminNotice.from(batch.startDailyBatch(day)), null);
    }

    @PostMapping("/admin/runs/{date}/repos/{owner}/{name}/reanalyze")
    ModelAndView reanalyze(
            @PathVariable("date") String date, @PathVariable("owner") String owner, @PathVariable("name") String name) {
        LocalDate day = pathDate(date);
        ReanalyzeResult result = batch.reanalyze(day, owner + "/" + name);
        if (result == ReanalyzeResult.NOT_FOUND) {
            throw notFound();
        }
        return redirect(day, AdminNotice.from(result), DisplayText.anchorId(owner, name));
    }

    @PostMapping("/admin/runs/{date}/preview-mail")
    ModelAndView resendPreview(@PathVariable("date") String date) {
        LocalDate day = pathDate(date);
        PreviewResendResult result = batch.resendPreview(day);
        if (result == PreviewResendResult.NOT_FOUND) {
            throw notFound();
        }
        return redirect(day, AdminNotice.from(result), null);
    }

    private static LocalDate pathDate(String value) {
        return parse(value).orElseThrow(AdminController::notFound);
    }

    private static Optional<LocalDate> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(value, DATE));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private static ModelAndView redirect(LocalDate date, AdminNotice notice, @Nullable String anchor) {
        String url =
                "/admin/runs/" + date.format(DATE) + "?notice=" + notice.name() + (anchor == null ? "" : "#" + anchor);
        RedirectView view = new RedirectView(url, true);
        view.setStatusCode(HttpStatus.SEE_OTHER);
        view.setExposeModelAttributes(false);
        return new ModelAndView(view);
    }
}
