package com.gitjoop.acceptance.support;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testcontainers.DockerClientFactory;

/**
 * 외부 네트워크 요청 감시. JVM 기본 {@link ProxySelector}를 바꿔, 나가는 연결을 모두 검사한다.
 *
 * <p>JDK {@code HttpClient}(Spring {@code RestClient} 기본), {@code HttpURLConnection}(jsoup), OkHttp(Anthropic SDK),
 * 일반 {@code Socket}(JDBC 등)은 연결 전에 기본 ProxySelector에 묻는다. 루프백과 Testcontainers Docker 호스트가 아닌 곳으로
 * 가는 연결은 기록하고, 닿을 수 없는 로컬 프록시({@code 127.0.0.1:1})로 돌려 실제로는 나가지 못하게 막는다.
 *
 * <p>한계: 프록시 설정을 직접 정한 클라이언트(예: {@code Proxy.NO_PROXY}를 명시)와 DNS 조회는 보지 못한다.
 */
public final class NetworkGuard extends ProxySelector {

    private static final Proxy BLACKHOLE_HTTP =
            new Proxy(Proxy.Type.HTTP, new InetSocketAddress(InetAddress.getLoopbackAddress(), 1));
    private static final Proxy BLACKHOLE_SOCKS =
            new Proxy(Proxy.Type.SOCKS, new InetSocketAddress(InetAddress.getLoopbackAddress(), 1));
    private static final Set<String> LOOPBACK = Set.of("localhost", "127.0.0.1", "::1", "[::1]", "0:0:0:0:0:0:0:1");

    private static final NetworkGuard INSTANCE = new NetworkGuard();

    private final List<URI> blocked = new CopyOnWriteArrayList<>();
    private volatile String dockerHost;
    private volatile boolean installed;

    private NetworkGuard() {}

    /** JVM 기본 ProxySelector로 설치한다. 여러 번 불러도 한 번만 설치한다. */
    public static synchronized NetworkGuard install() {
        if (!INSTANCE.installed) {
            INSTANCE.dockerHost = resolveDockerHost();
            ProxySelector.setDefault(INSTANCE);
            INSTANCE.installed = true;
        }
        return INSTANCE;
    }

    /** 막은 외부 요청 (기록을 지우기 전까지). */
    public List<URI> externalRequests() {
        return List.copyOf(blocked);
    }

    public void clear() {
        blocked.clear();
    }

    @Override
    public List<Proxy> select(URI uri) {
        if (uri == null) {
            throw new IllegalArgumentException("uri is null");
        }
        if (isAllowed(uri.getHost())) {
            return List.of(Proxy.NO_PROXY);
        }
        blocked.add(uri);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        return List.of(scheme.startsWith("http") || scheme.startsWith("ws") ? BLACKHOLE_HTTP : BLACKHOLE_SOCKS);
    }

    @Override
    public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
        // 막은 연결이 실패하는 것은 정상이다.
    }

    private boolean isAllowed(String host) {
        if (host == null) {
            return false;
        }
        String h = host.toLowerCase(Locale.ROOT);
        return LOOPBACK.contains(h) || h.startsWith("127.") || h.equals(dockerHost);
    }

    private static String resolveDockerHost() {
        try {
            return DockerClientFactory.instance().dockerHostIpAddress().toLowerCase(Locale.ROOT);
        } catch (RuntimeException e) {
            return "localhost";
        }
    }
}
