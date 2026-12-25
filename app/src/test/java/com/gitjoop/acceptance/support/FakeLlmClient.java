package com.gitjoop.acceptance.support;

import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.llm.LlmClientException;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmRequest.Model;
import com.gitjoop.batch.llm.LlmResponse;
import com.gitjoop.batch.llm.LlmResponse.StopReason;
import com.gitjoop.core.testsupport.MutableClock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * 가짜 LLM. 응답 내용·끝난 이유·토큰 수·실패·지연을 정한다 (01-backend-setup.md §5.1, F-024, F-025, F-032).
 *
 * <ul>
 *   <li>{@link #defaultBehavior}: 모든 요청에 쓰는 동작. 기본은 {@link Behavior#success(String)} (입력 1000, 출력 500 토큰).</li>
 *   <li>{@link #forPrompt}: 사용자 프롬프트에 글자가 들어 있으면(예: 레포 이름) 그 동작을 쓴다. 먼저 등록한 것이 이긴다.</li>
 *   <li>요청의 모델 선택({@link Model#MAIN}·{@link Model#FALLBACK}, DEC-45)마다 다른 동작을 줄 수 있다:
 *       {@link #forPrompt(String, Behavior, Behavior)}, {@link #defaultBehavior(Behavior, Behavior)}. 동작 하나만 주면 두 모델에
 *       같은 동작을 쓴다(그래서 거절만 정하면 다시 요청도 거절이다).</li>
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
            Duration advanceClock,
            String refusalCategory,
            String refusalExplanation) {

        public static final String DEFAULT_TEXT = "{}";

        public static Behavior success(String text) {
            return new Behavior(text, StopReason.END_TURN, 1_000, 500, false, Duration.ZERO, Duration.ZERO, null, null);
        }

        /**
         * 거절 응답(BE-106): 끝난 이유 REFUSAL, 글 없음, 입력 1000·출력 0 토큰, 거절 분류·설명({@code stop_details}, 없으면
         * {@code null}).
         */
        public static Behavior refusal(String category, String explanation) {
            return success("")
                    .withStopReason(StopReason.REFUSAL)
                    .withTokens(1_000, 0)
                    .withRefusal(category, explanation);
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
            return new Behavior(
                    text,
                    stopReason,
                    inputTokens,
                    outputTokens,
                    fail,
                    sleep,
                    advanceClock,
                    refusalCategory,
                    refusalExplanation);
        }

        public Behavior withStopReason(StopReason stopReason) {
            return new Behavior(
                    text,
                    stopReason,
                    inputTokens,
                    outputTokens,
                    fail,
                    sleep,
                    advanceClock,
                    refusalCategory,
                    refusalExplanation);
        }

        public Behavior withTokens(long inputTokens, long outputTokens) {
            return new Behavior(
                    text,
                    stopReason,
                    inputTokens,
                    outputTokens,
                    fail,
                    sleep,
                    advanceClock,
                    refusalCategory,
                    refusalExplanation);
        }

        public Behavior withFail(boolean fail) {
            return new Behavior(
                    text,
                    stopReason,
                    inputTokens,
                    outputTokens,
                    fail,
                    sleep,
                    advanceClock,
                    refusalCategory,
                    refusalExplanation);
        }

        /** 응답 전에 실제로 기다린다. */
        public Behavior withSleep(Duration sleep) {
            return new Behavior(
                    text,
                    stopReason,
                    inputTokens,
                    outputTokens,
                    fail,
                    sleep,
                    advanceClock,
                    refusalCategory,
                    refusalExplanation);
        }

        /** 거절 분류·설명({@code stop_details.category}·{@code explanation}). */
        public Behavior withRefusal(String refusalCategory, String refusalExplanation) {
            return new Behavior(
                    text,
                    stopReason,
                    inputTokens,
                    outputTokens,
                    fail,
                    sleep,
                    advanceClock,
                    refusalCategory,
                    refusalExplanation);
        }

        /** 응답 직전에 테스트 시계를 이만큼 앞으로 민다. */
        public Behavior withAdvanceClock(Duration advanceClock) {
            return new Behavior(
                    text,
                    stopReason,
                    inputTokens,
                    outputTokens,
                    fail,
                    sleep,
                    advanceClock,
                    refusalCategory,
                    refusalExplanation);
        }
    }

    private final MutableClock clock;
    /** 모델 선택별 동작. */
    private record ByModel(Behavior main, Behavior fallback) {

        Behavior of(Model model) {
            return model == Model.FALLBACK ? fallback : main;
        }
    }

    private final Map<String, Function<LlmRequest, Behavior>> byPrompt = new ConcurrentHashMap<>();
    private final List<String> promptOrder = new CopyOnWriteArrayList<>();
    private final List<LlmRequest> requests = new CopyOnWriteArrayList<>();
    private volatile ByModel defaultBehavior;

    public FakeLlmClient(MutableClock clock) {
        this.clock = clock;
        reset();
    }

    public void reset() {
        byPrompt.clear();
        promptOrder.clear();
        requests.clear();
        Behavior initial = Behavior.success(Behavior.DEFAULT_TEXT);
        defaultBehavior = new ByModel(initial, initial);
    }

    public void defaultBehavior(Behavior behavior) {
        defaultBehavior(behavior, behavior);
    }

    /** 모든 요청에 쓰는 동작: 주 모델 요청에는 {@code main}, 거절 뒤 다시 요청에는 {@code fallback}. */
    public void defaultBehavior(Behavior main, Behavior fallback) {
        this.defaultBehavior = new ByModel(main, fallback);
    }

    /** 사용자 프롬프트에 {@code contains}가 들어 있는 요청에 이 동작을 쓴다. */
    public void forPrompt(String contains, Behavior behavior) {
        forPrompt(contains, behavior, behavior);
    }

    /** 사용자 프롬프트에 {@code contains}가 들어 있는 요청에, 주 모델이면 {@code main}, 다시 요청이면 {@code fallback}을 쓴다. */
    public void forPrompt(String contains, Behavior main, Behavior fallback) {
        ByModel byModel = new ByModel(main, fallback);
        forPrompt(contains, request -> byModel.of(request.model()));
    }

    /** 사용자 프롬프트에 {@code contains}가 들어 있는 요청에, 받은 요청을 보고 정한 동작을 쓴다 (예: 메시지에 적힌 근거 ID를 그대로 돌려줌). */
    public void forPrompt(String contains, Function<LlmRequest, Behavior> answer) {
        if (byPrompt.put(contains, answer) == null) {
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
        return new LlmResponse(
                behavior.text(),
                behavior.stopReason(),
                behavior.inputTokens(),
                behavior.outputTokens(),
                behavior.refusalCategory(),
                behavior.refusalExplanation());
    }

    private Behavior behaviorFor(LlmRequest request) {
        String prompt = request.userPrompt() == null ? "" : request.userPrompt();
        for (String key : promptOrder) {
            if (prompt.contains(key)) {
                return byPrompt.get(key).apply(request);
            }
        }
        return defaultBehavior.of(request.model());
    }
}
