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
public record AnalysisOutput(String hook, String oneLiner, String easyExplanation, String reason,
                             List<String> evidenceIds, String detail) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public AnalysisOutput {
        evidenceIds = List.copyOf(evidenceIds);
    }

    /** 응답 본문을 읽는다. 형식에 맞지 않으면 빈 값. */
    public static Optional<AnalysisOutput> parse(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (JacksonException e) {
            return Optional.empty();
        }
        if (root == null || !root.isObject()) {
            return Optional.empty();
        }
        String hook = string(root, "hook");
        String oneLiner = string(root, "oneLiner");
        String easy = string(root, "easyExplanation");
        String detail = string(root, "detail");
        if (hook == null || oneLiner == null || easy == null || detail == null) {
            return Optional.empty();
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
        return Optional.of(new AnalysisOutput(hook, oneLiner, easy, reason, ids, detail));
    }

    /**
     * 저장할 근거 ID: 이 레포 입력에서 허용한 값만, 순서대로, 중복 없이 (02-architecture.md §6.3).
     * 세 형식 밖의 값이나 입력에 주지 않은 릴리스 태그는 버린다.
     */
    public List<String> evidenceIdsWithin(Set<String> allowed) {
        return evidenceIds.stream().map(String::strip).filter(allowed::contains).distinct().toList();
    }

    static String toJsonArray(List<String> values) {
        return JSON.writeValueAsString(values);
    }

    private static String string(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node != null && node.isString() ? node.asString() : null;
    }
}
