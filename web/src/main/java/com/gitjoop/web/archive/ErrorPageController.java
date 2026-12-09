package com.gitjoop.web.archive;

import com.gitjoop.core.view.SiteView;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

/**
 * 오류 경로(서블릿 컨테이너의 오류 디스패치). Boot 기본 {@code BasicErrorController}를 대신해
 * Accept와 상관없이 HTML 오류 화면을 돌려준다 (02-architecture.md §6.1 "오류 응답", §6.2 W12, gitjoop-docs#19·#64).
 *
 * <ul>
 *   <li>어느 경로에도 맞지 않는 주소 등 404 → {@code error/404}(W12), 404.</li>
 *   <li>5xx(처리되지 않은 예외 포함) → {@code error/500}, 그 상태 코드.</li>
 *   <li>그 밖의 4xx(405 등) → 상태 코드는 그대로 두고 {@code error/404} 화면(meta도 W12). 오류 경로를 직접 열면 404
 *       (02-architecture.md §6.1 "오류 응답", gitjoop-docs#64).</li>
 * </ul>
 *
 * <p>{@code @Controller}라서 공통 모델 속성({@code site}, {@code theme}, 기본 {@code meta})도 함께 들어간다.
 */
@Controller
class ErrorPageController implements ErrorController {

    private final ErrorPages errors;

    ErrorPageController(SiteView site) {
        this.errors = new ErrorPages(new ArchivePages(site));
    }

    @RequestMapping("${server.error.path:${error.path:/error}}")
    ModelAndView error(HttpServletRequest request) {
        HttpStatus status = statusOf(request);
        if (status.is5xxServerError()) {
            return errors.serverError(status);
        }
        return errors.notFound(status.is4xxClientError() ? status : HttpStatus.NOT_FOUND);
    }

    /**
     * 오류 디스패치의 상태 코드. 코드가 없으면 예외가 있을 때 500, 없을 때(오류 경로를 직접 연 경우) 404로 본다.
     * 모르는 코드는 500으로 본다.
     */
    private static HttpStatus statusOf(HttpServletRequest request) {
        Object code = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        if (code instanceof Integer value) {
            HttpStatus status = HttpStatus.resolve(value);
            return status != null ? status : HttpStatus.INTERNAL_SERVER_ERROR;
        }
        return request.getAttribute(RequestDispatcher.ERROR_EXCEPTION) != null
                ? HttpStatus.INTERNAL_SERVER_ERROR
                : HttpStatus.NOT_FOUND;
    }
}
