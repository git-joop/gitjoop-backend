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

    private boolean isAdminPath(HttpServletRequest request) {
        String path = paths.getPathWithinApplication(request).replaceAll("/{2,}", "/");
        return path.equals(ADMIN_PATH) || path.startsWith(ADMIN_PATH + "/");
    }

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
