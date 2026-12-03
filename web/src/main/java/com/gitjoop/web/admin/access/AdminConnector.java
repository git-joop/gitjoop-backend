package com.gitjoop.web.admin.access;

import java.util.OptionalInt;
import org.apache.catalina.connector.Connector;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;

/**
 * 실제 서블릿 서버가 뜰 때 일반 웹 포트 외에 관리 포트의 Tomcat 커넥터를 하나 더 연다
 * ({@code 02-architecture.md} §6.5 "접속 제한", F-033). 커넥터는 {@link AdminProperties#address()}에만 연다.
 *
 * <p>MockMvc처럼 실제 서버가 없으면 {@link #customize}가 불리지 않고 {@link #localPort()}는 비어 있다.
 */
public class AdminConnector implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {

    private final AdminProperties properties;
    private volatile Connector connector;

    public AdminConnector(AdminProperties properties) {
        this.properties = properties;
    }

    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        Connector admin = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
        admin.setPort(properties.port());
        admin.setProperty("address", properties.address());
        factory.addAdditionalConnectors(admin);
        this.connector = admin;
    }

    /** 실제로 열린 관리 커넥터의 포트(설정이 {@code 0}이면 열린 뒤의 포트). 서버가 없거나 아직 열리지 않았으면 빈 값. */
    public OptionalInt localPort() {
        Connector admin = connector;
        if (admin == null) {
            return OptionalInt.empty();
        }
        int port = admin.getLocalPort();
        return port > 0 ? OptionalInt.of(port) : OptionalInt.empty();
    }
}
