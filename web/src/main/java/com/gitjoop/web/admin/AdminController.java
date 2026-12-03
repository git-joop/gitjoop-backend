package com.gitjoop.web.admin;

import com.gitjoop.core.admin.AdminQueryService;
import com.gitjoop.core.port.AdminBatchPort;
import com.gitjoop.core.port.PreviewResendResult;
import com.gitjoop.core.port.ReanalyzeResult;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.format.DisplayText;
import com.gitjoop.mail.send.DailyMailService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;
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

/**
 * 관리 페이지 (02-architecture.md §6.5 "화면과 경로", F-033~F-039). 접속 제한은 {@code admin.access.AdminAccessFilter}가
 * 먼저 하므로 여기 오는 요청은 관리 포트·허용된 {@code Host}·(POST면) 같은 {@code Origin}이다.
 *
 * <p>요청 값 확인 → {@link AdminQueryService}·{@link AdminBatchPort} 호출 → 모델 → 템플릿 이름만 한다(02 §3). "지금 도는
 * 날짜"({@link AdminBatchPort#runningDates()})는 여기서 받아 조회 서비스에 넘긴다. 실행 결과는 세션 없이 리다이렉트 주소의
 * {@code ?notice=}로 넘긴다.
 *
 * <p>날짜 경로는 엄격한 {@code yyyy-MM-dd}이고 틀리면 404, 배치 실행 POST의 {@code date}가 틀리거나 없으면 400이다. 404·400은
 * 오류 디스패치의 일반 오류 화면(W12)으로 그린다.
 */
@Controller
class AdminController {

    /** 날짜 경로·값은 {@code yyyy-MM-dd}(KST)다. ISO 형식은 엄격해서 {@code 2026-1-5}, {@code 2026-02-30}을 거절한다. */
    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final String CONFIRMED = "yes";

    private final AdminQueryService admin;
    private final AdminBatchPort batch;
    private final DailyMailService mail;
    private final AdminPages pages;

    AdminController(AdminQueryService admin, AdminBatchPort batch, DailyMailService mail, SiteView site) {
        this.admin = admin;
        this.batch = batch;
        this.mail = mail;
        this.pages = new AdminPages(site);
    }

    // ── 화면 ──────────────────────────────────────────────────

    /** A1 날짜별 상태 (F-035). */
    @GetMapping("/admin")
    ModelAndView runs() {
        return new ModelAndView(AdminPages.RUNS)
                .addObject("runs", admin.runList(batch.runningDates()))
                .addObject("meta", pages.runs());
    }

    /** A2 날짜 상세 (F-036). {@code daily_run} 행이 없어도 200(빈 상세 + 실행 버튼). */
    @GetMapping("/admin/runs/{date}")
    ModelAndView run(@PathVariable("date") String date) {
        AdminRunDetailView run = admin.runDetail(pathDate(date), batch.runningDates());
        return new ModelAndView(AdminPages.RUN)
                .addObject("run", run)
                .addObject("meta", pages.run(run.summary().dateLabel()));
    }

    /** A3 메일 보기 (F-036): 그날 소개 행으로 지금 다시 조립한 미리보기 메일 HTML. 소개 행이 없으면 404. */
    @GetMapping("/admin/runs/{date}/mail")
    ResponseEntity<String> mail(@PathVariable("date") String date) {
        String html = admin.mailDigest(pathDate(date))
                .map(digest -> mail.composePreview(digest).html())
                .orElseThrow(AdminController::notFound);
        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(html);
    }

    /** A4 AI 입력 (F-036). 그날 그 레포의 소개 행이 없으면 404. 상세 수집이 실패했으면 프롬프트 없이 200. */
    @GetMapping("/admin/runs/{date}/repos/{owner}/{name}/input")
    ModelAndView input(@PathVariable("date") String date, @PathVariable("owner") String owner,
                       @PathVariable("name") String name) {
        LocalDate day = pathDate(date);
        String fullName = owner + "/" + name;
        return admin.inputView(day, fullName, batch.analysisInput(day, fullName))
                .map(input -> new ModelAndView(AdminPages.INPUT)
                        .addObject("input", input)
                        .addObject("meta", pages.input()))
                .orElseThrow(AdminController::notFound);
    }

    /** A5 설정 확인. 읽기만 한다. */
    @GetMapping("/admin/settings")
    ModelAndView settings() {
        return new ModelAndView(AdminPages.SETTINGS)
                .addObject("settings", admin.settings())
                .addObject("meta", pages.settings());
    }

    // ── 실행 ──────────────────────────────────────────────────

    /**
     * 배치 실행 (F-037). 운영·미리보기 모드 꺼짐이고 {@code confirm=yes}가 없으면 실행하지 않고 확인 화면(200). 그 밖에는
     * 시작을 맡기고 303 → A2.
     */
    @PostMapping("/admin/batch")
    ModelAndView startBatch(@RequestParam(name = "date", required = false) String date,
                            @RequestParam(name = "confirm", required = false) String confirm) {
        LocalDate day = parse(date).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        if (admin.batchNeedsConfirmation() && !CONFIRMED.equals(confirm)) {
            return new ModelAndView(AdminPages.CONFIRM)
                    .addObject("confirm", admin.confirm(day))
                    .addObject("meta", pages.confirm());
        }
        return redirect(day, AdminNotice.from(batch.startDailyBatch(day)), null);
    }

    /** 다시 분석 (F-038). 끝날 때까지 기다린 뒤 303 → A2의 그 레포 행. 그날 그 레포의 소개 행이 없으면 404. */
    @PostMapping("/admin/runs/{date}/repos/{owner}/{name}/reanalyze")
    ModelAndView reanalyze(@PathVariable("date") String date, @PathVariable("owner") String owner,
                           @PathVariable("name") String name) {
        LocalDate day = pathDate(date);
        ReanalyzeResult result = batch.reanalyze(day, owner + "/" + name);
        if (result == ReanalyzeResult.NOT_FOUND) {
            throw notFound();
        }
        return redirect(day, AdminNotice.from(result), DisplayText.anchorId(owner, name));
    }

    /** 미리보기 다시 보내기 (F-039). 끝날 때까지 기다린 뒤 303 → A2. 그날 행이 없으면 404. */
    @PostMapping("/admin/runs/{date}/preview-mail")
    ModelAndView resendPreview(@PathVariable("date") String date) {
        LocalDate day = pathDate(date);
        PreviewResendResult result = batch.resendPreview(day);
        if (result == PreviewResendResult.NOT_FOUND) {
            throw notFound();
        }
        return redirect(day, AdminNotice.from(result), null);
    }

    // ── 도우미 ────────────────────────────────────────────────

    /** 날짜 경로. 형식이 틀리면 조회 없이 404 (02 §6.1·§6.5). */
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

    /** 303 → {@code /admin/runs/{date}?notice={notice}[#{anchor}]}. 모델 속성은 주소에 붙이지 않는다. */
    private static ModelAndView redirect(LocalDate date, AdminNotice notice, String anchor) {
        String url = "/admin/runs/" + date.format(DATE) + "?notice=" + notice.name()
                + (anchor == null ? "" : "#" + anchor);
        RedirectView view = new RedirectView(url, true);
        view.setStatusCode(HttpStatus.SEE_OTHER);
        view.setExposeModelAttributes(false);
        return new ModelAndView(view);
    }
}
