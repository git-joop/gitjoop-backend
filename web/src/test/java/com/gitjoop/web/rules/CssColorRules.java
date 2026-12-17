package com.gitjoop.web.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** 공개 CSS의 옅은 토큰 색(06-code-rules.md W-3)과, 그림자·그라데이션을 쓸 수 있는 곳(DESIGN.md §11.3). */
public final class CssColorRules {

    static final String DECORATION = "[FS-6] 그림자·그라데이션은 DESIGN.md §11.3이 정한 곳에만 씁니다.";

    /** 토큰 색을 옅게 하는 식. 이 모양과 똑같은 것만 색 검사에서 지운다. */
    static final Pattern TRANSLUCENT_TOKEN =
            Pattern.compile("color-mix\\(in srgb, var\\(--[a-z0-9-]+\\) \\d+%, transparent\\)");

    static final Pattern GRADIENT_FUNCTION = Pattern.compile("(?<![a-z-])(?:linear|radial)-gradient\\(");
    static final Pattern SHADOW = Pattern.compile("(?<![a-z-])(box-shadow|text-shadow)\\s*:\\s*([^;}]+)");

    /** 그림자: 구독 버튼과 주운 레포 판. 밝은 화면만. */
    static final Set<String> SHADOW_ALLOWED = Set.of(".burrow .subscribe-form .button", ".home-board");
    /** 그라데이션: 첫 화면 하늘(밤하늘 별 포함). */
    static final Set<String> GRADIENT_ALLOWED = Set.of(".home-hero::before");

    private CssColorRules() {}

    public static String withoutTranslucentTokens(String css) {
        return TRANSLUCENT_TOKEN.matcher(css).replaceAll(" ");
    }

    /** 색 속성 값에서 그라데이션 함수 이름을 지운 글자. 안의 색은 그대로 남는다. */
    public static String withoutGradientNames(String value) {
        return GRADIENT_FUNCTION.matcher(value).replaceAll("(");
    }

    /** §11.3이 정한 곳 밖의 그림자·그라데이션과 어두운 화면의 그림자. */
    public static List<String> misplacedDecorations(String css) {
        List<String> out = new ArrayList<>();
        for (TemplateRules.CssRule rule : TemplateRules.rules(css)) {
            List<String> selectors = TemplateRules.selectors(rule);
            if (rule.body().contains("gradient(") && !GRADIENT_ALLOWED.containsAll(selectors)) {
                out.add(TemplateRules.at(DECORATION, rule.selector() + " (그라데이션)"));
            }
            if (rule.body().contains("drop-shadow(")) {
                out.add(TemplateRules.at(DECORATION, rule.selector() + " (drop-shadow)"));
            }
            SHADOW.matcher(rule.body()).results().forEach(m -> {
                boolean none = m.group(2).trim().equals("none");
                boolean allowed = m.group(1).equals("box-shadow")
                        && SHADOW_ALLOWED.containsAll(selectors)
                        && !rule.media().contains("dark");
                if (!none && !allowed) {
                    out.add(TemplateRules.at(DECORATION, rule.selector() + " (" + m.group(1) + ")"));
                }
            });
        }
        return out;
    }
}
