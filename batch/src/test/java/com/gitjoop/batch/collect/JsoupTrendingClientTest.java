package com.gitjoop.batch.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.ServerSocket;
import org.junit.jupiter.api.Test;

/** 실제 구현이 요청을 1번만 하고, 오류를 {@link TrendingFetchException}으로 알리는지 로컬 서버로 확인한다. */
class JsoupTrendingClientTest {

    @Test
    void 정상_응답을_파싱한다() {
        try (StubTrendingServer server = new StubTrendingServer(200, TrendingSamples.read(TrendingSamples.DAILY))) {
            assertThat(new JsoupTrendingClient(server.url()).fetchDaily()).hasSize(16);
            assertThat(server.requests()).isEqualTo(1);
        }
    }

    @Test
    void 서버_오류면_다시_요청하지_않고_예외() {
        try (StubTrendingServer server = new StubTrendingServer(503, "")) {
            assertThatThrownBy(() -> new JsoupTrendingClient(server.url()).fetchDaily())
                    .isInstanceOf(TrendingFetchException.class);
            assertThat(server.requests()).isEqualTo(1);
        }
    }

    @Test
    void 연결할_수_없으면_예외() throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        assertThatThrownBy(() -> new JsoupTrendingClient("http://127.0.0.1:" + port + "/trending").fetchDaily())
                .isInstanceOf(TrendingFetchException.class);
    }

    @Test
    void 실제_주소는_Trending_daily_전체_목록이다() {
        assertThat(JsoupTrendingClient.DAILY_URL).isEqualTo("https://github.com/trending?since=daily");
    }
}
