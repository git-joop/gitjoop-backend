package com.gitjoop.acceptance.support;

import com.gitjoop.batch.analyze.LlmClient;
import com.gitjoop.batch.analyze.LlmClientException;
import com.gitjoop.batch.analyze.LlmRequest;
import com.gitjoop.batch.analyze.LlmResponse;
import com.gitjoop.batch.analyze.LlmResponse.StopReason;
import com.gitjoop.core.testsupport.MutableClock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 가짜 LLM. 응답 내용·끝난 이유·토큰 수·실패·지연을 정한다 (01-backend-setup.md §5.1, F-024, F-025, F-032).
 *
 * <ul>
 *   <li>{@link #defaultBehavior}: 모든 요청에 쓰는 동작. 기본은 {@link Behavior#success(String)} (입력 1000, 출력 500 토큰).</li>
 *   <li>{@link #forPrompt}: 사용자 프롬프트에 글자가 들어 있으면(예: 레포 이름) 그 동작을 쓴다. 먼저 등록한 것이 이긴다.</li>
 * </ul>
 * 지연은 실제로 기다리는 시간({@code sleep})과, 응답 직전에 {@link MutableClock}을 앞으로 미는 시간({@code advanceClock})을 따로 정한다.
 * 기다리는 중에 스레드가 끊기면(마감 취소) {@link LlmClientException}을 던진다. 여러 스레드에서 동시에 불러도 안전하다.
 */
public class FakeLlmClient implements LlmClient {

    /** 동작 하나. */
    public record Behavior(
            String text,
            StopReason stopReason,
            long inputTokens,
            long outputTokens,
            boolean fail,
            Duration sleep,
            Duration advanceClock) {

        public static final String DEFAULT_TEXT = "{}";

        public static Behavior success(String text) {
            return new Behavior(text, StopReason.END_TURN, 1_000, 500, false, Duration.ZERO, Duration.ZERO);
        }

        /** 응답은 오지만 끝난 이유가 다름 (REFUSAL·MAX_TOKENS → 짧은 소개, F-024). */
        public static Behavior stop(StopReason reason) {
            return success(DEFAULT_TEXT).withStopReason(reason);
        }

        /** 호출 실패 ({@link LlmClientException}). */
        public static Behavior failure() {
            return success(DEFAULT_TEXT).withFail(true);
        }

        public Behavior withText(String text) {
            return new Behavior(text, stopReason, inputTokens, outputTokens, fail, sleep, advanceClock);
        }

        public Behavior withStopReason(StopReason stopReason) {
            return new Behavior(text, stopReason, inputTokens, outputTokens, fail, sleep, advanceClock);
        }

        public Behavior withTokens(long inputTokens, long outputTokens) {
            return new Behavior(text, stopReason, inputTokens, outputTokens, fail, sleep, advanceClock);
        }

        public Behavior withFail(boolean fail) {
            return new Behavior(text, stopReason, inputTokens, outputTokens, fail, sleep, advanceClock);
        }

        /** 응답 전에 실제로 기다린다. */
        public Behavior withSleep(Duration sleep) {
            return new Behavior(text, stopReason, inputTokens, outputTokens, fail, sleep, advanceClock);
        }

        /** 응답 직전에 테스트 시계를 이만큼 앞으로 민다. */
        public Behavior withAdvanceClock(Duration advanceClock) {
            return new Behavior(text, stopReason, inputTokens, outputTokens, fail, sleep, advanceClock);
        }
    }

    private final MutableClock clock;
    private final Map<String, Behavior> byPrompt = new ConcurrentHashMap<>();
    private final List<String> promptOrder = new CopyOnWriteArrayList<>();
    private final List<LlmRequest> requests = new CopyOnWriteArrayList<>();
    private volatile Behavior defaultBehavior;

    public FakeLlmClient(MutableClock clock) {
        this.clock = clock;
        reset();
    }

    public void reset() {
        byPrompt.clear();
        promptOrder.clear();
        requests.clear();
        defaultBehavior = Behavior.success(Behavior.DEFAULT_TEXT);
    }

    public void defaultBehavior(Behavior behavior) {
        this.defaultBehavior = behavior;
    }

    /** 사용자 프롬프트에 {@code contains}가 들어 있는 요청에 이 동작을 쓴다. */
    public void forPrompt(String contains, Behavior behavior) {
        if (byPrompt.put(contains, behavior) == null) {
            promptOrder.add(contains);
        }
    }

    /** 받은 요청 (받은 순서). */
    public List<LlmRequest> requests() {
        return List.copyOf(requests);
    }

    public long requestsContaining(String text) {
        return requests.stream()
                .filter(r -> r.userPrompt() != null && r.userPrompt().contains(text))
                .count();
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        requests.add(request);
        Behavior behavior = behaviorFor(request);
        if (!behavior.sleep().isZero()) {
            try {
                Thread.sleep(behavior.sleep());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new LlmClientException("가짜 LLM 대기 중 취소됨 (acceptance)", e);
            }
        }
        if (!behavior.advanceClock().isZero()) {
            clock.advance(behavior.advanceClock());
        }
        if (behavior.fail()) {
            throw new LlmClientException("가짜 LLM 실패 (acceptance)");
        }
        return new LlmResponse(behavior.text(), behavior.stopReason(), behavior.inputTokens(), behavior.outputTokens());
    }

    private Behavior behaviorFor(LlmRequest request) {
        String prompt = request.userPrompt() == null ? "" : request.userPrompt();
        for (String key : promptOrder) {
            if (prompt.contains(key)) {
                return byPrompt.get(key);
            }
        }
        return defaultBehavior;
    }
}
