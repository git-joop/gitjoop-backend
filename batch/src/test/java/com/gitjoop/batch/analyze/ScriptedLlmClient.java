package com.gitjoop.batch.analyze;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** 테스트용 LLM. 사용자 프롬프트에 레포 이름이 들어 있으면 그 레포의 동작을 쓰고, 받은 요청을 기록한다. */
class ScriptedLlmClient implements LlmClient {

    static final String VALID = """
            {"hook":"제목","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,"evidenceIds":[],"detail":"자세히"}""";

    final List<LlmRequest> requests = new CopyOnWriteArrayList<>();
    final Map<String, Function<LlmRequest, LlmResponse>> byRepo = new ConcurrentHashMap<>();
    volatile Function<LlmRequest, LlmResponse> defaultBehavior = r -> ok(VALID);

    static LlmResponse ok(String text) {
        return new LlmResponse(text, LlmResponse.StopReason.END_TURN, 1_000, 500);
    }

    void reset() {
        requests.clear();
        byRepo.clear();
        defaultBehavior = r -> ok(VALID);
    }

    void on(String fullName, Function<LlmRequest, LlmResponse> behavior) {
        byRepo.put(fullName, behavior);
    }

    long requestsFor(String fullName) {
        return requests.stream().filter(r -> r.userPrompt().contains("- 이름: " + fullName + "\n")).count();
    }

    LlmRequest requestFor(String fullName) {
        return requests.stream().filter(r -> r.userPrompt().contains("- 이름: " + fullName + "\n"))
                .reduce((first, second) -> second).orElseThrow(); // 가장 최근 요청
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        requests.add(request);
        return byRepo.entrySet().stream()
                .filter(e -> request.userPrompt().contains("- 이름: " + e.getKey() + "\n"))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(defaultBehavior)
                .apply(request);
    }

    static void sleep(Duration d) {
        try {
            Thread.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmClientException("취소됨", e);
        }
    }
}
