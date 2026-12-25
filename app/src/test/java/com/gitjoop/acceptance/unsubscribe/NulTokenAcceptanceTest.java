package com.gitjoop.acceptance.unsubscribe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.RealServerClient;
import com.gitjoop.acceptance.support.RealServerTest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * TE-034: NUL 문자({@code %00})가 든 수신 거부 토큰 (F-008, F-009, 02-architecture.md §4.4 "요청 값의 NUL 문자", BE-115). 실제 서버
 * 포트로 보낸다.
 *
 * <p>토큰은 실제 구독자의 토큰에 NUL을 끼운 것이라, NUL을 지우고 찾으면 그 구독자가 지워진다. POST 둘은 처리 중 예외가 나도
 * 응답이 같으므로 예외 로그가 없는지도 본다.
 */
@RealServerTest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("F-008·F-009 NUL이 든 수신 거부 토큰")
class NulTokenAcceptanceTest extends UnsubscribeAcceptanceSupport {

    private static final String READER = "reader@example.com";
    private static final String UNKNOWN = "unknown-token";
    private static final String FAILURE_LOG = "수신 거부 처리 중 예외";

    @LocalServerPort
    private int port;

    private RealServerClient server;
    private String token;

    /** 응답에서 비교하는 것: 상태 코드, 이동 주소, 본문. */
    private record Reply(int status, Optional<String> location, String body) {

        static Reply of(HttpResponse<String> response) {
            return new Reply(response.statusCode(), response.headers().firstValue("Location"), response.body());
        }
    }

    @BeforeEach
    void subscribe() {
        server = new RealServerClient(port);
        token = data.activeSubscriber(READER).getUnsubscribeToken();
    }

    private List<String> tokensWithNul() {
        return List.of("%00", token + "%00", "%00" + token, token.substring(0, 5) + "%00" + token.substring(5));
    }

    private Reply openPage(String encodedToken) throws Exception {
        return Reply.of(server.get("/unsubscribe?token=" + encodedToken));
    }

    private Reply pressButton(String encodedToken) throws Exception {
        return Reply.of(server.postForm("/unsubscribe", "token=" + encodedToken));
    }

    private Reply oneClick(String encodedToken) throws Exception {
        return Reply.of(server.postForm("/unsubscribe/one-click?token=" + encodedToken, "List-Unsubscribe=One-Click"));
    }

    @Test
    @DisplayName("F-008: 수신 거부 화면은 모르는 토큰과 같은 완료 화면이고 구독자가 남는다. 맞는 토큰이면 버튼 화면이다")
    void pageTreatsNulAsUnknown() throws Exception {
        Reply unknown = openPage(UNKNOWN);
        assertThat(unknown.status()).isEqualTo(200);
        assertThat(unknown.body()).contains("수신 거부가 완료됐어요");

        for (String nul : tokensWithNul()) {
            assertThat(openPage(nul)).as("토큰 %s", nul).isEqualTo(unknown);
        }

        assertThat(exists(READER)).isTrue();
        assertThat(openPage(token).body()).as("맞는 토큰").contains("수신 거부</button>");
    }

    @Test
    @DisplayName("F-008: 수신 거부 POST는 모르는 토큰과 같은 303이고 구독자가 남는다. 맞는 토큰이면 지워진다")
    void buttonTreatsNulAsUnknown(CapturedOutput output) throws Exception {
        Reply unknown = pressButton(UNKNOWN);
        assertThat(unknown.status()).isEqualTo(303);
        assertThat(unknown.location()).hasValueSatisfying(l -> assertThat(l).endsWith("/unsubscribe/done"));

        for (String nul : tokensWithNul()) {
            assertThat(pressButton(nul)).as("토큰 %s", nul).isEqualTo(unknown);
            assertThat(exists(READER)).as("토큰 %s", nul).isTrue();
        }

        assertThat(output.getAll()).doesNotContain(FAILURE_LOG);
        assertThat(pressButton(token)).isEqualTo(unknown);
        assertThat(exists(READER)).as("맞는 토큰").isFalse();
    }

    @Test
    @DisplayName("F-009: 원클릭 POST는 모르는 토큰과 같은 200이고 구독자가 남는다. 맞는 토큰이면 지워진다")
    void oneClickTreatsNulAsUnknown(CapturedOutput output) throws Exception {
        Reply unknown = oneClick(UNKNOWN);
        assertThat(unknown).isEqualTo(new Reply(200, Optional.empty(), ""));

        for (String nul : tokensWithNul()) {
            assertThat(oneClick(nul)).as("토큰 %s", nul).isEqualTo(unknown);
            assertThat(exists(READER)).as("토큰 %s", nul).isTrue();
        }

        assertThat(output.getAll()).doesNotContain(FAILURE_LOG);
        assertThat(oneClick(token)).isEqualTo(unknown);
        assertThat(exists(READER)).as("맞는 토큰").isFalse();
    }
}
