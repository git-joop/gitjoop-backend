package com.gitjoop.web.archive;

import com.gitjoop.core.view.SiteView;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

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
