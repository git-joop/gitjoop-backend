package com.gitjoop.acceptance.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.batch.analyze.LlmClientException;
import com.gitjoop.batch.analyze.LlmRequest;
import com.gitjoop.batch.analyze.LlmResponse;
import com.gitjoop.batch.analyze.LlmResponse.StopReason;
import com.gitjoop.batch.collect.TrendingFetchException;
import com.gitjoop.batch.detail.GitHubClientException;
import com.gitjoop.batch.repoinfo.FetchedRepoInfo;
import com.gitjoop.batch.repoinfo.RepoImageException;
import com.gitjoop.batch.repoinfo.RepoInfoClientException;
import com.gitjoop.batch.repoinfo.RepoName;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.mail.send.MailSendException;
import com.gitjoop.mail.send.OutgoingMail;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** 가짜 외부 연동의 동작 확인 (앱 없이). */
class FakeExternalClientsTest {

    MutableClock clock = new MutableClock();

    @Test
    void Trending_시나리오와_네트워크_오류() {
        FakeTrendingClient client = new FakeTrendingClient();

        assertThat(client.fetchDaily()).hasSize(25);
        client.respondWith(TrendingFixtures.nineItems());
        assertThat(client.fetchDaily()).hasSize(9);
        client.respondWith(TrendingFixtures.blankStars());
        assertThat(client.fetchDaily().get(4).totalStars()).isNull();
        client.failWithNetworkError();
        assertThatThrownBy(client::fetchDaily).isInstanceOf(TrendingFetchException.class);
        assertThat(client.calls()).isEqualTo(4);

        client.reset();
        assertThat(client.calls()).isZero();
        assertThat(client.fetchDaily()).hasSize(25);
    }

    @Test
    void GitHub_레포별_응답과_실패() {
        FakeGitHubClient client = new FakeGitHubClient();
        client.givenRepo("a/b", FakeGitHubClient.RepoResponse.of("a/b").withChangelog("## 1.0"));
        client.givenFailure("c/d");

        assertThat(client.fetchRepo("a", "b").fullName()).isEqualTo("a/b");
        assertThat(client.fetchReadme("a", "b")).isPresent();
        assertThat(client.fetchChangelog("a", "b")).contains("## 1.0");
        assertThat(client.fetchReleases("a", "b")).isEmpty();
        assertThatThrownBy(() -> client.fetchRepo("c", "d")).isInstanceOf(GitHubClientException.class);
        assertThatThrownBy(() -> client.fetchRepo("x", "y")).isInstanceOf(GitHubClientException.class);
        assertThat(client.callsFor("a/b")).isEqualTo(4);
    }

    @Test
    void 레포_정보_이름_id_묶음_응답과_모르는_레포_null_묶음_실패() {
        FakeRepoInfoClient client = new FakeRepoInfoClient();
        client.givenRepo("a/b", FakeRepoInfoClient.Response.of("a/b").withStars(42));

        List<FetchedRepoInfo> byName = client.fetchByNames(List.of(new RepoName("a", "b"), new RepoName("x", "y")));
        assertThat(byName.getFirst().info().stars()).isEqualTo(42);
        assertThat(byName.getFirst().nodeId()).isEqualTo(FakeRepoInfoClient.nodeIdOf("a/b"));
        assertThat(byName.get(1)).as("모르는 레포는 null(삭제·비공개)").isNull();
        assertThat(client.fetchByIds(List.of(FakeRepoInfoClient.nodeIdOf("a/b")))
                        .getFirst()
                        .usesCustomOpenGraphImage())
                .isFalse();
        client.failAll();
        assertThatThrownBy(() -> client.fetchByIds(List.of("R_x"))).isInstanceOf(RepoInfoClientException.class);
        assertThat(client.calls()).hasSize(3);

        client.reset();
        assertThat(client.calls()).isEmpty();
        assertThat(client.fetchByNames(List.of(new RepoName("a", "b"))).getFirst())
                .isNull();
    }

    @Test
    void 레포_이미지_정한_주소는_PNG_모르는_주소는_실패() {
        FakeRepoImageClient client = new FakeRepoImageClient();
        String url = FakeRepoImageClient.HOST + "1/a";
        client.givenImage(url, 40, 20);

        assertThat(client.download(URI.create(url)).contentType()).isEqualTo("image/png");
        assertThat(client.download(URI.create(url)).bytes()).isNotEmpty();
        assertThatThrownBy(() -> client.download(URI.create(FakeRepoImageClient.HOST + "2/b")))
                .isInstanceOf(RepoImageException.class);
        assertThat(client.calls()).hasSize(3);
    }

    @Test
    void LLM_성공_끝난_이유_토큰_실패를_정한다() {
        FakeLlmClient client = new FakeLlmClient(clock);
        client.forPrompt(
                "owner1/repo1",
                FakeLlmClient.Behavior.success("{\"hook\":\"h\"}").withTokens(123, 45));
        client.forPrompt("owner2/repo2", FakeLlmClient.Behavior.stop(StopReason.REFUSAL));
        client.forPrompt("owner3/repo3", FakeLlmClient.Behavior.failure());

        LlmResponse ok = client.complete(request("owner1/repo1"));
        assertThat(ok.text()).isEqualTo("{\"hook\":\"h\"}");
        assertThat(ok.inputTokens()).isEqualTo(123);
        assertThat(ok.outputTokens()).isEqualTo(45);
        assertThat(client.complete(request("owner2/repo2")).stopReason()).isEqualTo(StopReason.REFUSAL);
        assertThatThrownBy(() -> client.complete(request("owner3/repo3"))).isInstanceOf(LlmClientException.class);
        assertThat(client.complete(request("other/repo")).stopReason()).isEqualTo(StopReason.END_TURN);
        assertThat(client.requests()).hasSize(4);
        assertThat(client.requestsContaining("owner1/repo1")).isEqualTo(1);
    }

    @Test
    void LLM_지연은_시계를_밀거나_실제로_기다리고_취소되면_실패한다() throws Exception {
        FakeLlmClient client = new FakeLlmClient(clock);
        client.forPrompt("slow-clock", FakeLlmClient.Behavior.success("{}").withAdvanceClock(Duration.ofMinutes(30)));
        client.forPrompt("slow-real", FakeLlmClient.Behavior.success("{}").withSleep(Duration.ofMinutes(5)));

        client.complete(request("slow-clock"));
        assertThat(LocalDateTime.now(clock)).isEqualTo(MutableClock.DEFAULT_START.plusMinutes(30));

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<Throwable> thrown = new CompletableFuture<>();
            Future<?> call = executor.submit(() -> {
                try {
                    client.complete(request("slow-real"));
                } catch (Throwable t) {
                    thrown.complete(t);
                }
            });
            while (client.requestsContaining("slow-real") == 0) {
                Thread.onSpinWait();
            }
            call.cancel(true);
            assertThat(thrown.get(5, TimeUnit.SECONDS)).isInstanceOf(LlmClientException.class);
        }
    }

    @Test
    void 메일은_모으기만_하고_정한_주소는_실패한다() {
        RecordingMailSender sender = new RecordingMailSender();
        sender.failFor("bad@example.test");

        assertThat(sender.send(mail("a@example.test")).messageId()).isEqualTo("fake-1");
        assertThatThrownBy(() -> sender.send(mail("bad@example.test"))).isInstanceOf(MailSendException.class);
        assertThat(sender.send(mail("b@example.test")).messageId()).isEqualTo("fake-2");

        assertThat(sender.sent()).extracting(m -> m.mail().to()).containsExactly("a@example.test", "b@example.test");
        assertThat(sender.attempts()).hasSize(3);
        assertThat(sender.sentTo("a@example.test")).hasSize(1);
    }

    private static LlmRequest request(String userPrompt) {
        return new LlmRequest("system", userPrompt, "{}", 1_000);
    }

    private static OutgoingMail mail(String to) {
        return new OutgoingMail("from@example.test", to, "제목", "<p>html</p>", "text", null);
    }
}
