package com.gitjoop.batch.describe;

import com.gitjoop.batch.analyze.LlmClient;
import com.gitjoop.batch.analyze.LlmRequest;
import com.gitjoop.batch.analyze.LlmResponse;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** 레포 설명 테스트용 LLM. 판단 요청과 설명 요청을 스키마로 나눠 정해 둔 응답을 돌려주고, 받은 요청을 기록한다. */
class FakeDescribeLlm implements LlmClient {

    static final String VALID = """
            {"summary":"한 문장","features":["기능 하나","기능 둘","기능 셋"],"category":"DEV_TOOLS",\
            "what":["무엇을 **해요**."],"how":{"paragraphs":["이렇게 `run` 해요."],\
            "flow":[{"name":"하나","description":"첫 단계"},{"name":"둘","description":"둘째"},{"name":"셋","description":"셋째"}]},\
            "who":["개발자에게 맞아요."],"changeNote":"설치 방법이 바뀌었어요"}""";

    final List<LlmRequest> requests = new CopyOnWriteArrayList<>();
    volatile Function<LlmRequest, LlmResponse> describe = r -> ok(VALID);
    volatile Function<LlmRequest, LlmResponse> judge = r -> ok(judgement(false));

    static LlmResponse ok(String text) {
        return new LlmResponse(text, LlmResponse.StopReason.END_TURN, 100_000, 10_000);
    }

    static String judgement(boolean affects) {
        return "{\"affects\":" + affects + ",\"reason\":\"이유 한 줄\"}";
    }

    void reset() {
        requests.clear();
        describe = r -> ok(VALID);
        judge = r -> ok(judgement(false));
    }

    List<LlmRequest> judgeRequests() {
        return requests.stream().filter(FakeDescribeLlm::isJudge).toList();
    }

    List<LlmRequest> describeRequests() {
        return requests.stream().filter(r -> !isJudge(r)).toList();
    }

    private static boolean isJudge(LlmRequest r) {
        return r.jsonSchema().equals(DescribePrompt.JUDGE_SCHEMA);
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        requests.add(request);
        return isJudge(request) ? judge.apply(request) : describe.apply(request);
    }
}
