package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.llm.LlmClientException;
import com.gitjoop.batch.llm.LlmResponse;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** AI 응답 판정과 실패 이유 문구 (F-024, F-036, 02-architecture.md §6.5). */
class AnalysisVerdictTest {

    private static LlmResponse response(String text, LlmResponse.StopReason stop) {
        return new LlmResponse(text, stop, 10, 10);
    }

    // ── 기능 설명이 없는 글 (BE-133, DEC-54, 02-architecture.md §6.6 ③) ──

    static final String NO_FEATURES = "기능 설명이 없음 (detail.sections)";

    static final String FEATURE = """
            {"title":"회의를 정리해요","blocks":[{"type":"paragraph","text":"할 일을 뽑아요"}]}""";

    /** 기능 소제목 말고는 모두 글이 있는 나머지 칸. */
    static final String OTHERS = """
            "extras":["자막도 만들어요"],"recentChanges":[{"version":"v2","date":"2026-11-24","items":["새 기능"]}],\
            "who":["회의가 많은 팀에 맞아요"],"notes":["아직 베타예요"]""";

    static final String NO_OTHERS = """
            "extras":[],"recentChanges":[],"who":[],"notes":[]""";

    private static final String TITLES_ONLY = """
            [{"title":"회의를 정리해요","blocks":[]},{"title":"자막을 만들어요","blocks":[]}]""";

    private static final String EMPTY_BLOCKS = """
            [{"title":"회의를 정리해요","blocks":[
               {"type":"paragraph","text":" \\n "},
               {"type":"list","items":[]},{"type":"list","items":[""," "]},
               {"type":"flow","steps":[]},{"type":"flow","steps":[{"name":" ","description":""}]}]},
             {"title":"자막을 만들어요","blocks":[
               {"type":"columns","style":"compare","caption":"설명","columns":[{"name":"","lines":[" "]}],"result":"결과"},
               {"type":"code","text":"\\n  \\n"},{"type":"code","text":"```\\n```"}]}]""";

    static String body(String sections, String others) {
        return """
                {"hook":"제목","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,\
                "detail":{"overview":["어떤 도구예요"],"sections":%s,%s}}""".formatted(sections, others);
    }

    static Stream<Arguments> 기능_설명이_없는_글() {
        return Stream.of(
                Arguments.of("빈 배열", body("[]", NO_OTHERS)),
                Arguments.of("제목만 있음", body(TITLES_ONLY, NO_OTHERS)),
                Arguments.of("블록이 모두 버려짐", body(EMPTY_BLOCKS, NO_OTHERS)),
                Arguments.of("빈 배열, 다른 칸에는 글", body("[]", OTHERS)),
                Arguments.of("제목만 있음, 다른 칸에는 글", body(TITLES_ONLY, OTHERS)),
                Arguments.of("블록이 모두 버려짐, 다른 칸에는 글", body(EMPTY_BLOCKS, OTHERS)));
    }

    /** 응답과, 저장되는 기능 소제목. */
    static Stream<Arguments> 기능_설명이_있는_글() {
        return Stream.of(
                Arguments.of(
                        "빈 소제목이 섞임",
                        body("[{\"title\":\"빈 것\",\"blocks\":[]}," + FEATURE + "]", OTHERS),
                        List.of("회의를 정리해요")),
                Arguments.of("title이 빔", body("[" + FEATURE.replace("회의를 정리해요", " ") + "]", OTHERS), List.of("더 알아보기")),
                Arguments.of("예시 상자 하나뿐", oneBlock("""
                        {"type":"code","text":"$ meet run"}"""), List.of("써 보기")),
                Arguments.of("흐름 그림 하나뿐", oneBlock("""
                        {"type":"flow","steps":[{"name":"녹음","description":""}]}"""), List.of("써 보기")),
                Arguments.of("나란히 놓는 그림 하나뿐", oneBlock("""
                        {"type":"columns","style":"link","caption":"","columns":[{"name":"앱","lines":[]}],"result":""}"""), List.of("써 보기")));
    }

    private static String oneBlock(String block) {
        return body("[{\"title\":\"써 보기\",\"blocks\":[" + block + "]}]", OTHERS);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("기능_설명이_없는_글")
    void BE_133_블록이_남은_기능_소제목이_없으면_실패(String name, String body) {
        assertThat(AnalysisVerdict.judge(response(body, LlmResponse.StopReason.END_TURN)))
                .isEqualTo(new AnalysisVerdict.Failed(NO_FEATURES));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("기능_설명이_있는_글")
    void BE_133_내용_있는_기능_소제목이_1개라도_있으면_전체_소개(String name, String body, List<String> titles) {
        assertThat(AnalysisVerdict.judge(response(body, LlmResponse.StopReason.END_TURN)))
                .isInstanceOf(AnalysisVerdict.Full.class);
    }

    /** 응답을 끝까지 읽은 뒤에 보므로, 뒤쪽 칸의 형식 오류가 먼저다. */
    @Test
    void BE_133_기능_설명이_없고_다른_칸의_형식도_틀리면_형식_오류가_이유다() {
        String valid = body("[]", OTHERS);
        assertFormatFailure(valid.replace("[\"자막도 만들어요\"]", "null"), "detail.extras");
        assertFormatFailure(valid.replace("\"items\":[\"새 기능\"]", "\"items\":1"), "detail.recentChanges[0].items");
        assertFormatFailure(valid.replace("\"who\":", "\"whom\":"), "detail.who");
        assertFormatFailure(valid.replace("[\"아직 베타예요\"]", "\"글\""), "detail.notes");
        assertFormatFailure(valid.replace("[\"어떤 도구예요\"]", "[]"), "detail.overview");
        assertFormatFailure(
                body(
                        "[{\"title\":\"제목만\",\"blocks\":[]},{\"title\":\"틀림\",\"blocks\":[{\"type\":\"table\"}]}]",
                        OTHERS),
                "detail.sections[1].blocks[0].type");
    }

    private static void assertFormatFailure(String body, String path) {
        assertThat(AnalysisVerdict.judge(response(body, LlmResponse.StopReason.END_TURN)))
                .isEqualTo(new AnalysisVerdict.Failed("응답을 읽을 수 없음: detail 형식이 아님 (" + path + ")"));
    }

    @Test
    void BE_133_다시_돌아온_소개_형식은_기능_설명을_보지_않는다() {
        String body = "{\"hook\":\"돌아왔어요\",\"reason\":\"새 기능\",\"evidenceIds\":[]}";
        assertThat(AnalysisVerdict.judgeReturn(response(body, LlmResponse.StopReason.END_TURN)))
                .isInstanceOf(AnalysisVerdict.Returned.class);
    }

    @Test
    void 정해진_JSON이면_전체_소개() {
        assertThat(AnalysisVerdict.judge(response(ScriptedLlmClient.VALID, LlmResponse.StopReason.END_TURN)))
                .isInstanceOfSatisfying(
                        AnalysisVerdict.Full.class,
                        full -> assertThat(full.output().hook()).isEqualTo("제목"));
    }

    @Test
    void refusal과_max_tokens는_본문이_JSON이어도_실패() {
        assertThat(AnalysisVerdict.judge(response(ScriptedLlmClient.VALID, LlmResponse.StopReason.REFUSAL)))
                .isEqualTo(new AnalysisVerdict.Failed("거절(분류 없음)"));
        assertThat(AnalysisVerdict.judge(response(ScriptedLlmClient.VALID, LlmResponse.StopReason.MAX_TOKENS)))
                .isEqualTo(new AnalysisVerdict.Failed("응답이 MAX_TOKENS로 끝남"));
    }

    @Test
    void 읽을_수_없는_응답은_읽지_못한_이유를_담는다() {
        assertThat(AnalysisVerdict.judge(response("  ", LlmResponse.StopReason.END_TURN)))
                .isEqualTo(new AnalysisVerdict.Failed("응답을 읽을 수 없음: 본문이 비어 있음"));
        assertThat(AnalysisVerdict.judge(response("[1]", LlmResponse.StopReason.END_TURN)))
                .isEqualTo(new AnalysisVerdict.Failed("응답을 읽을 수 없음: JSON 객체가 아님"));
        assertThat(AnalysisVerdict.judge(response(
                        "{\"hook\":\"h\",\"oneLiner\":\"o\",\"easyExplanation\":1}", LlmResponse.StopReason.END_TURN)))
                .isEqualTo(new AnalysisVerdict.Failed("응답을 읽을 수 없음: 문자열 필드가 없음 (easyExplanation)"));
        assertThat(AnalysisVerdict.judge(response("not json", LlmResponse.StopReason.OTHER)))
                .isInstanceOfSatisfying(
                        AnalysisVerdict.Failed.class,
                        f -> assertThat(f.reason()).startsWith("응답을 읽을 수 없음: JSON이 아님 ("));
    }

    @Test
    void 호출_실패는_예외_메시지를_담고_메시지가_없으면_예외_이름() {
        assertThat(AnalysisVerdict.callFailure(new LlmClientException("HTTP 529 overloaded")))
                .isEqualTo("호출 실패: HTTP 529 overloaded");
        assertThat(AnalysisVerdict.callFailure(new IllegalStateException())).isEqualTo("호출 실패: IllegalStateException");
    }
}
