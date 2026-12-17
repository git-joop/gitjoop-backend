package com.gitjoop.web.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/**
 * 06-code-rules.md FS-7 "스크립트 파일 표" (FE-017, gitjoop-docs#203). 자바스크립트 파일과 그 파일을 부르는 템플릿은 이 표의 짝뿐이다. 허용하는 짝의
 * 목록이지 검사를 빼는 예외가 아니다(G-1). 새 JS 파일은 설계가 문서 표에 줄을 더한 뒤 여기에도 더한다.
 */
public final class ScriptTable {

    /** {@code static/js/}의 파일 이름 → 그 파일을 부르는 템플릿들({@code templates/} 기준 경로). */
    public static final Map<String, Set<String>> FILES = Map.of(
            "archive.js", Set.of("pages/repo-archive.html"),
            "detail.js", Set.of("pages/archive-detail.html", "pages/repo.html"));

    static final String ADVICE = "은 스크립트 파일 표에 없습니다. 새 스크립트는 설계에 물어 표에 더한 뒤 쓰세요. (design/06-code-rules.md FS-7)";

    private ScriptTable() {}

    /**
     * {@code path}(templates/ 기준 경로) 템플릿의 {@code <script>}가 모두 내용이 비고 {@code th:src="@{/js/…}"}·{@code defer}(또는
     * {@code type="module"})이며 (파일, 템플릿) 짝이 표에 있는지. 표에 없는 템플릿에는 {@code <script>}가 없어야 한다.
     */
    public static List<String> violations(String path, String content) {
        List<String> out = new ArrayList<>();
        String html = TemplateRules.withoutComments(content);
        for (Element script : Jsoup.parse(html).select("script")) {
            if (!script.data().isBlank()) {
                out.add(TemplateRules.at(TemplateRules.FS7, path + " (인라인 <script>)"));
            }
            if (!script.hasAttr("th:src")) {
                out.add(TemplateRules.at(TemplateRules.FS7, path + " (<script>에 th:src 없음)"));
            }
            if (!script.hasAttr("defer") && !script.attr("type").equalsIgnoreCase("module")) {
                out.add(TemplateRules.at(TemplateRules.FS7, path + " (<script>에 defer·type=\"module\" 없음)"));
            }
            String src = TemplateRules.scriptSource(script);
            if (!script.hasAttr("th:src")) {
                continue;
            }
            if (src.isEmpty()) {
                out.add(TemplateRules.at(TemplateRules.FS7, path + " (<script>의 th:src가 빔)"));
                continue;
            }
            String file = src.startsWith("/js/") ? src.substring("/js/".length()) : src;
            if (!src.startsWith("/js/") || !FILES.getOrDefault(file, Set.of()).contains(path)) {
                out.add("[FS-7] " + path + ": " + src + ADVICE);
            }
        }
        return out;
    }
}
