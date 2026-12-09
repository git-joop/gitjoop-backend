package com.gitjoop.batch.analyze;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 응답 (planning/03 §4.4 출력 필드). {@code changeSummary}는 없다 (gitjoop-docs#41).
 *
 * <p>응답 내용은 검증하지 않는다(DEC-14). 다만 정해진 형식으로 읽을 수 없으면(JSON이 아님, 객체가 아님,
 * 문자열 필드 {@code hook}·{@code oneLiner}·{@code easyExplanation}·{@code detail}이 없음) 읽기 실패로 보고 짧은 소개가 된다 (F-024).
 */
public record AnalysisOutput(
        String hook, String oneLiner, String easyExplanation, String reason, List<String> evidenceIds, String detail) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public AnalysisOutput {
        evidenceIds = List.copyOf(evidenceIds);
    }

    /** 응답 본문을 읽는다. 형식에 맞지 않으면 빈 값. */
    public static Optional<AnalysisOutput> parse(String text) {
        return Optional.ofNullable(read(text).output());
    }

    /**
     * 응답 본문을 읽은 결과. 읽었으면 {@code output}이 있고 {@code failure}가 null, 읽지 못했으면 반대다.
     *
     * @param failure 읽지 못한 이유 (관리 페이지에 보이는 {@code ai_failure_reason}의 뒷부분, F-036)
     */
    public record Read(AnalysisOutput output, String failure) {
        static Read ok(AnalysisOutput output) {
            return new Read(output, null);
        }

        static Read fail(String failure) {
            return new Read(null, failure);
        }
    }

    /** 응답 본문을 읽는다. 형식에 맞지 않으면 그 이유를 돌려준다. */
    public static Read read(String text) {
        if (text == null || text.isBlank()) {
            return Read.fail("본문이 비어 있음");
        }
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (JacksonException e) {
            return Read.fail("JSON이 아님 (" + e.getOriginalMessage() + ")");
        }
        if (root == null || !root.isObject()) {
            return Read.fail("JSON 객체가 아님");
        }
        String hook = string(root, "hook");
        String oneLiner = string(root, "oneLiner");
        String easy = string(root, "easyExplanation");
        String detail = string(root, "detail");
        if (hook == null || oneLiner == null || easy == null || detail == null) {
            List<String> missing = new ArrayList<>();
            if (hook == null) missing.add("hook");
            if (oneLiner == null) missing.add("oneLiner");
            if (easy == null) missing.add("easyExplanation");
            if (detail == null) missing.add("detail");
            return Read.fail("문자열 필드가 없음 (" + String.join(", ", missing) + ")");
        }
        String reason = string(root, "reason");
        if (reason != null && reason.isBlank()) {
            reason = null;
        }
        List<String> ids = new ArrayList<>();
        JsonNode idsNode = root.get("evidenceIds");
        if (idsNode != null && idsNode.isArray()) {
            for (JsonNode id : idsNode) {
                if (id.isString()) {
                    ids.add(id.asString());
                }
            }
        }
        return Read.ok(new AnalysisOutput(hook, oneLiner, easy, reason, ids, detail));
    }

    /**
     * 저장할 근거 ID: 이 레포 입력에서 허용한 값만, 순서대로, 중복 없이 (02-architecture.md §6.3).
     * 세 형식 밖의 값이나 입력에 주지 않은 릴리스 태그는 버린다.
     */
    public List<String> evidenceIdsWithin(Set<String> allowed) {
        return evidenceIds.stream()
                .map(String::strip)
                .filter(allowed::contains)
                .distinct()
                .toList();
    }

    static String toJsonArray(List<String> values) {
        return JSON.writeValueAsString(values);
    }

    private static String string(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node != null && node.isString() ? node.asString() : null;
    }
}
