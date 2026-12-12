package com.gitjoop.web.admin.access;

import java.util.OptionalInt;
import org.apache.catalina.connector.Connector;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;

public class AdminConnector implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {

    private final AdminProperties properties;
    private volatile @Nullable Connector connector;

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

    public OptionalInt localPort() {
        Connector admin = connector;
        if (admin == null) {
            return OptionalInt.empty();
        }
        int port = admin.getLocalPort();
        return port > 0 ? OptionalInt.of(port) : OptionalInt.empty();
    }
}
