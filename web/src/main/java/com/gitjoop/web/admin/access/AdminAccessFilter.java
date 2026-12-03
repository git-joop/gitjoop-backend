package com.gitjoop.web.admin.access;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

/**
 * 관리 페이지 접속 제한 ({@code 02-architecture.md} §6.5 "접속 제한", F-033, DEC-29). 모든 요청에 대해 아래 순서로 보고,
 * 거절하면 컨트롤러를 부르지 않고 오류 상태로 끝낸다(화면은 오류 디스패치의 일반 오류 화면, W12).
 *
 * <ol>
 *   <li>일반 포트로 온 관리 경로({@code /admin}, {@code /admin/**}) → 404.</li>
 *   <li>관리 포트로 온 관리 경로 밖의 요청 → 404.</li>
 *   <li>관리 포트 요청의 {@code Host} 이름이 {@code localhost}·{@code 127.0.0.1}·{@code [::1]}이 아니면 403(포트는 보지 않음).
 *       DNS 리바인딩을 막는다. {@code Host}가 없어도 403.</li>
 *   <li>관리 경로의 상태를 바꾸는 요청(GET·HEAD·OPTIONS 밖, 곧 POST)은 {@code Origin}이 {@code {scheme}://{Host}}와 같아야 한다.
 *       없거나 다르면 403.</li>
 * </ol>
 *
 * <p>관리 포트는 실제로 열린 관리 커넥터의 포트({@link AdminConnector#localPort()}, 설정이 {@code 0}이면 열린 뒤의 포트)이고,
 * 실제 서버가 없는 MockMvc에서는 설정값({@link AdminProperties#port()})이다. 요청이 들어온 포트는 클라이언트가 바꿀 수 있는
 * {@code Host} 헤더가 아니라 받은 커넥터의 포트({@link HttpServletRequest#getLocalPort()})로 본다.
 *
 * <p>오류 디스패치({@code /error})는 걸러내지 않는다({@link OncePerRequestFilter} 기본값). 그래서 거절한 요청도 일반 오류 화면을 그린다.
 */
@Component
public class AdminAccessFilter extends OncePerRequestFilter implements Ordered {

    static final String ADMIN_PATH = "/admin";
    private static final Set<String> ALLOWED_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final AdminProperties properties;
    private final ObjectProvider<AdminConnector> connector;
    private final UrlPathHelper paths = new UrlPathHelper();

    public AdminAccessFilter(AdminProperties properties, ObjectProvider<AdminConnector> connector) {
        this.properties = properties;
        this.connector = connector;
        paths.setUrlDecode(true);
        paths.setRemoveSemicolonContent(true);
    }

    /** 문자 인코딩 필터 바로 뒤, 다른 필터보다 먼저 거른다. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean adminPort = request.getLocalPort() == adminPort();
        boolean adminPath = isAdminPath(request);
        if (adminPort != adminPath) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        if (adminPort) {
            String host = request.getHeader(HttpHeaders.HOST);
            if (!isAllowedHost(host)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            if (!SAFE_METHODS.contains(request.getMethod().toUpperCase(Locale.ROOT))
                    && !isSameOrigin(request.getHeader(HttpHeaders.ORIGIN), request.getScheme(), host)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private int adminPort() {
        AdminConnector admin = connector.getIfAvailable();
        if (admin != null) {
            var opened = admin.localPort();
            if (opened.isPresent()) {
                return opened.getAsInt();
            }
        }
        return properties.port();
    }

    /** 디코딩·세미콜론 내용 제거·겹친 {@code /} 합치기를 한 경로가 {@code /admin}이거나 {@code /admin/}으로 시작하는지. */
    private boolean isAdminPath(HttpServletRequest request) {
        String path = paths.getPathWithinApplication(request).replaceAll("/{2,}", "/");
        return path.equals(ADMIN_PATH) || path.startsWith(ADMIN_PATH + "/");
    }

    /** {@code Host} 헤더의 이름 부분(포트 제외)이 허용 목록에 있는지. IPv6는 {@code [::1]}처럼 대괄호째 비교한다. */
    static boolean isAllowedHost(String host) {
        if (host == null || host.isBlank()) {
            return false;
        }
        String value = host.strip().toLowerCase(Locale.ROOT);
        String name;
        if (value.startsWith("[")) {
            int end = value.indexOf(']');
            if (end < 0) {
                return false;
            }
            name = value.substring(0, end + 1);
        } else {
            int colon = value.indexOf(':');
            name = colon < 0 ? value : value.substring(0, colon);
        }
        return ALLOWED_HOSTS.contains(name);
    }

    private static boolean isSameOrigin(String origin, String scheme, String host) {
        return origin != null && origin.strip().equalsIgnoreCase(scheme + "://" + host.strip());
    }
}
