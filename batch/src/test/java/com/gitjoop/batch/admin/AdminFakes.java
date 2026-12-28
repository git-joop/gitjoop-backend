package com.gitjoop.batch.admin;

import com.gitjoop.batch.collect.TrendingClient;
import com.gitjoop.batch.collect.TrendingFetchException;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.detail.GitHubClient;
import com.gitjoop.batch.detail.GitHubClientException;
import com.gitjoop.batch.detail.GitHubRelease;
import com.gitjoop.batch.detail.GitHubRepoInfo;
import com.gitjoop.batch.detail.RepoFile;
import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmResponse;
import com.gitjoop.batch.support.Pauser;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.mail.send.MailSendResult;
import com.gitjoop.mail.send.MailSender;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/** 관리 실행 흐름 테스트의 가짜 외부 연동. 모두 받은 요청을 기록한다. */
final class AdminFakes {

    private AdminFakes() {}

    /** 레포 12개(owner1/repo1 … owner12/repo12)의 Trending 목록. {@link #fail}이면 예외. */
    static final class Trending implements TrendingClient {
        final AtomicInteger calls = new AtomicInteger();
        volatile boolean fail;
        volatile Runnable onFetch = () -> {};

        static String name(int rank) {
            return "owner" + rank + "/repo" + rank;
        }

        @Override
        public List<TrendingItem> fetchDaily() {
            calls.incrementAndGet();
            onFetch.run();
            if (fail) {
                throw new TrendingFetchException("Trending 요청 실패: 503");
            }
            List<TrendingItem> items = new ArrayList<>();
            for (int rank = 1; rank <= 12; rank++) {
                items.add(new TrendingItem(rank, name(rank), "설명 " + rank, "Go", 10_000 - rank, 500 - rank));
            }
            return items;
        }

        @Override
        public List<TrendingItem> fetchWeekly(LocalDate runDate) {
            throw new TrendingFetchException("가짜 주간 네트워크 오류");
        }

        void reset() {
            calls.set(0);
            fail = false;
            onFetch = () -> {};
        }
    }

    /** GitHub. {@link #failing}에 든 레포는 실패한다. */
    static final class GitHub implements GitHubClient {
        final AtomicInteger calls = new AtomicInteger();
        final Set<String> failing = ConcurrentHashMap.newKeySet();
        volatile Runnable onCall = () -> {};

        private void call(String owner, String name) {
            calls.incrementAndGet();
            onCall.run();
            if (failing.contains(owner + "/" + name)) {
                throw new GitHubClientException(owner + "/" + name + " 요청 실패: 500");
            }
        }

        @Override
        public GitHubRepoInfo fetchRepo(String owner, String name) {
            call(owner, name);
            return new GitHubRepoInfo(owner + "/" + name, "설명", Instant.parse("2024-01-01T00:00:00Z"), 100);
        }

        @Override
        public Optional<String> fetchReadme(String owner, String name) {
            call(owner, name);
            return Optional.of("# " + owner + "/" + name + "\nREADME");
        }

        @Override
        public Optional<String> fetchChangelog(String owner, String name) {
            call(owner, name);
            return Optional.empty();
        }

        @Override
        public List<GitHubRelease> fetchReleases(String owner, String name) {
            call(owner, name);
            return List.of();
        }

        /** 문서 없음. */
        @Override
        public List<RepoFile> fetchFiles(String owner, String name) {
            return List.of();
        }

        @Override
        public Optional<String> fetchDocument(String owner, String name, String path) {
            return Optional.empty();
        }

        void reset() {
            calls.set(0);
            failing.clear();
            onCall = () -> {};
        }
    }

    /** LLM. 기본 응답은 부를 때마다 다른 hook("훅 n")을 담은 정상 JSON. 레포마다 응답을 바꿀 수 있다. */
    static final class Llm implements LlmClient {
        final List<LlmRequest> requests = new CopyOnWriteArrayList<>();
        final Map<String, Function<LlmRequest, LlmResponse>> byRepo = new ConcurrentHashMap<>();
        final AtomicInteger counter = new AtomicInteger();

        static LlmResponse ok(String hook) {
            return new LlmResponse("""
                    {"hook":"%s","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,"detail":{"overview":["자세히"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""".formatted(hook), LlmResponse.StopReason.END_TURN, 1_000, 500);
        }

        static LlmResponse refusal() {
            return new LlmResponse("거절", LlmResponse.StopReason.REFUSAL, 800, 5);
        }

        static boolean about(LlmRequest request, String fullName) {
            return request.userPrompt().contains("- 이름: " + fullName + "\n");
        }

        long requestsFor(String fullName) {
            return requests.stream().filter(r -> about(r, fullName)).count();
        }

        LlmRequest lastFor(String fullName) {
            return requests.stream()
                    .filter(r -> about(r, fullName))
                    .reduce((a, b) -> b)
                    .orElseThrow();
        }

        @Override
        public LlmResponse complete(LlmRequest request) {
            requests.add(request);
            return byRepo.entrySet().stream()
                    .filter(e -> about(request, e.getKey()))
                    .map(Map.Entry::getValue)
                    .findFirst()
                    .orElse(r -> ok("훅 " + counter.incrementAndGet()))
                    .apply(request);
        }

        void reset() {
            requests.clear();
            byRepo.clear();
            counter.set(0);
        }
    }

    /** 메일 발송. 보낸 메일을 기록하고, {@link #failure}가 있으면 던진다. */
    static final class Mail implements MailSender {
        final List<OutgoingMail> sent = new CopyOnWriteArrayList<>();
        volatile RuntimeException failure;

        @Override
        public MailSendResult send(OutgoingMail mail) {
            if (failure != null) {
                throw failure;
            }
            sent.add(mail);
            return new MailSendResult("msg-" + sent.size());
        }

        List<String> recipients() {
            return sent.stream().map(OutgoingMail::to).toList();
        }

        void reset() {
            sent.clear();
            failure = null;
        }
    }

    /** 운영자 알림. */
    static final class Alerts implements OperatorAlertPort {
        final List<AlertType> types = new CopyOnWriteArrayList<>();

        @Override
        public void sendAlert(AlertType type, LocalDate runDate, String message) {
            types.add(type);
        }

        @Override
        public void checkConnection() {}

        void reset() {
            types.clear();
        }
    }

    /** 발송 속도 대기를 실제로 하지 않는다. */
    static final class NoPause implements Pauser {
        @Override
        public void pause(Duration duration) {}

        @Override
        public long nanoTime() {
            return System.nanoTime();
        }
    }
}
