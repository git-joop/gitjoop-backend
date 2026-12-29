package com.gitjoop.web.rules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** 공개 CSS의 옅은 토큰 색(06-code-rules.md W-3)과, 그림자·그라데이션을 쓸 수 있는 곳(DESIGN.md §11.3). */
public final class CssColorRules {

    static final String DECORATION =
            "[W-3] 그림자·그라데이션은 정한 곳에만 쓰고, 그림자는 어두운 화면에서 끕니다. 다른 곳에서는 지우고, 어두운 화면 블록에 box-shadow: none을 두세요."
                    + " (design/DESIGN.md §11.3, design/06-code-rules.md W-3)";

    /** 토큰 색을 옅게 하는 식. 이 모양과 똑같은 것만 색 검사에서 지운다. */
    static final Pattern TRANSLUCENT_TOKEN =
            Pattern.compile("color-mix\\(in srgb, var\\(--[a-z0-9-]+\\) \\d+%, transparent\\)");

    static final Pattern GRADIENT_FUNCTION = Pattern.compile("(?<![a-z-])(?:linear|radial)-gradient\\(");
    static final Pattern SHADOW = Pattern.compile("(?<![a-z-])(box-shadow|text-shadow)\\s*:\\s*([^;}]+)");

    /** 그림자: 구독 버튼(폼과 빈 상태), 문의 보내기 버튼, 주운 레포 판. 밝은 화면만. */
    static final Set<String> SHADOW_ALLOWED = Set.of(
            ".burrow .subscribe-form .button",
            ".burrow .contact-form .button",
            ".burrow .empty-state .button",
            ".home-board");
    /** 그라데이션: 첫 화면 하늘(밤하늘 별 포함), 읽는 화면의 머리 띠 하늘, 글이 짧은 화면의 하늘. */
    static final Set<String> GRADIENT_ALLOWED = Set.of(".home-hero::before", ".burrow-head", ".hill");

    /** 화면 폭 같은 다른 조건이 없는 어두운 화면 블록. 조건이 더 있으면 일부 화면에서만 꺼진다. */
    static final Pattern DARK_ONLY = Pattern.compile("@media\\s*\\(prefers-color-scheme:\\s*dark\\)");

    private CssColorRules() {}

    public static String withoutTranslucentTokens(String css) {
        return TRANSLUCENT_TOKEN.matcher(css).replaceAll(" ");
    }

    /** 색 속성 값에서 그라데이션 함수 이름을 지운 글자. 안의 색은 그대로 남는다. */
    public static String withoutGradientNames(String value) {
        return GRADIENT_FUNCTION.matcher(value).replaceAll("(");
    }

    /** §11.3이 정한 곳 밖의 그림자·그라데이션과, 어두운 화면에 새로 적거나 끄지 않은 그림자. */
    public static List<String> misplacedDecorations(String css) {
        List<String> out = new ArrayList<>();
        Set<String> shadowed = new LinkedHashSet<>();
        Set<String> turnedOff = new HashSet<>();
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
                if (!none && allowed) {
                    shadowed.addAll(selectors);
                    turnedOff.removeAll(selectors);
                }
                if (none
                        && m.group(1).equals("box-shadow")
                        && DARK_ONLY.matcher(rule.media()).matches()) {
                    turnedOff.addAll(selectors);
                }
            });
        }
        shadowed.removeAll(turnedOff);
        for (String selector : shadowed) {
            out.add(TemplateRules.at(DECORATION, selector + " (어두운 화면에서 끄지 않은 box-shadow)"));
        }
        return out;
    }
}
