package com.gitjoop.batch.analyze;

import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.llm.LlmClientException;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/** 테스트용 LLM. 사용자 프롬프트에 레포 이름이 들어 있으면 그 레포의 동작을 쓰고, 받은 요청과 부른 스레드를 기록한다. */
public class ScriptedLlmClient implements LlmClient {

    public static final String VALID = """
            {"hook":"제목","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,"detail":{"overview":["자세히"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""";

    final List<LlmRequest> requests = new CopyOnWriteArrayList<>();
    final Set<Thread> callers = ConcurrentHashMap.newKeySet();
    final Map<String, Function<LlmRequest, LlmResponse>> byRepo = new ConcurrentHashMap<>();
    volatile Function<LlmRequest, LlmResponse> defaultBehavior = r -> ok(VALID);

    static LlmResponse ok(String text) {
        return new LlmResponse(text, LlmResponse.StopReason.END_TURN, 1_000, 500);
    }

    void reset() {
        requests.clear();
        callers.clear();
        byRepo.clear();
        defaultBehavior = r -> ok(VALID);
    }

    void on(String fullName, Function<LlmRequest, LlmResponse> behavior) {
        byRepo.put(fullName, behavior);
    }

    long requestsFor(String fullName) {
        return requests.stream()
                .filter(r -> r.userPrompt().contains("- 이름: " + fullName + "\n"))
                .count();
    }

    LlmRequest requestFor(String fullName) {
        return requests.stream()
                .filter(r -> r.userPrompt().contains("- 이름: " + fullName + "\n"))
                .reduce((first, second) -> second)
                .orElseThrow(); // 가장 최근 요청
    }

    /** 요청이 {@code count}개 이상 올 때까지 기다린다. 오면 바로 깨어난다. 시간 안에 오지 않으면 {@code false}. */
    synchronized boolean awaitRequests(int count, Duration timeout) throws InterruptedException {
        long until = System.nanoTime() + timeout.toNanos();
        long left;
        while (requests.size() < count) {
            left = until - System.nanoTime();
            if (left <= 0) {
                return false;
            }
            TimeUnit.NANOSECONDS.timedWait(this, left);
        }
        return true;
    }

    /**
     * 지금까지 LLM을 부른 스레드가 모두 끝날 때까지 기다린다. 작업자는 같은 스레드에서 다음 행을 이어 부르므로, 다 끝났으면 그 뒤 새 호출은 올 수 없다.
     * 시간 안에 끝나지 않은 스레드가 있으면 {@code false}.
     */
    boolean joinCallers(Duration timeout) throws InterruptedException {
        long until = System.nanoTime() + timeout.toNanos();
        for (Thread caller : Set.copyOf(callers)) {
            long left = until - System.nanoTime();
            if (left <= 0 || !caller.join(Duration.ofNanos(left))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        callers.add(Thread.currentThread());
        requests.add(request);
        synchronized (this) {
            notifyAll();
        }
        return byRepo.entrySet().stream()
                .filter(e -> request.userPrompt().contains("- 이름: " + e.getKey() + "\n"))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(defaultBehavior)
                .apply(request);
    }

    static void sleep(Duration d) {
        sleep(d, false);
    }

    /** 잠든다. 인터럽트되면 {@code returnOnInterrupt}이면 그냥 돌아오고(응답이 같이 도착한 경우), 아니면 호출 오류. */
    static void sleep(Duration d, boolean returnOnInterrupt) {
        try {
            Thread.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (!returnOnInterrupt) {
                throw new LlmClientException("취소됨", e);
            }
        }
    }

    /** 인터럽트를 무시하고 기다린다(취소에 반응하지 않는 호출). 인터럽트 표시는 되살린다. */
    static void awaitIgnoringInterrupts(CountDownLatch latch) {
        boolean interrupted = false;
        while (true) {
            try {
                latch.await();
                break;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
