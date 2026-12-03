package com.gitjoop.web.admin.access;

import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * MockMvc로 관리 포트 요청을 만드는 도우미 (BE-037, gitjoop-docs#106). 실제 서버가 없는 MockMvc에서 관리 포트는 설정값
 * ({@code gitjoop.admin.port}, 기본 {@value #ADMIN_PORT})이고, 접속 필터는 받은 커넥터 포트({@code getLocalPort()})와
 * {@code Host}를 보므로 둘 다 넣는다. GET·HEAD·OPTIONS가 아닌 요청은 {@code Origin}도 {@code http://{Host}}로 넣어야 통과한다.
 * 관리 화면 컨트롤러 테스트(BE-041)도 이 도우미를 쓴다.
 */
public final class AdminRequests {

    /** MockMvc의 관리 포트 = {@code gitjoop.admin.port} 기본값. */
    public static final int ADMIN_PORT = 9090;

    private AdminRequests() {
    }

    /** 관리 포트로 들어온 요청: 받은 커넥터 포트 = 관리 포트, {@code Host}는 브라우저가 보낸 값(터널이면 19090). */
    public static MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request, String host) {
        return request.with(localPort(ADMIN_PORT)).header(HttpHeaders.HOST, host);
    }

    /** 요청을 받은 커넥터 포트. */
    public static RequestPostProcessor localPort(int port) {
        return request -> {
            request.setLocalPort(port);
            return request;
        };
    }
}
