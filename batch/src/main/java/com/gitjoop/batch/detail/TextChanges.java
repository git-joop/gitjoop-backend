package com.gitjoop.batch.detail;

import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.DeltaType;
import com.github.difflib.patch.Patch;
import java.util.ArrayList;
import java.util.List;

/** README 바뀐 부분·CHANGELOG 추가분 계산 (F-022). 줄 단위로 비교한다. */
final class TextChanges {

    /** README 바뀐 부분 앞뒤로 보여 줄 줄 수. */
    static final int README_CONTEXT_LINES = 2;

    private TextChanges() {}

    /**
     * README 바뀐 부분을 unified diff 형식(`-` 지운 줄, `+` 더한 줄, 앞뒤 {@value #README_CONTEXT_LINES}줄)으로 돌려준다.
     * 바뀐 것이 없으면 {@code null}.
     */
    static String readmeDiff(String before, String after) {
        List<String> a = lines(before);
        List<String> b = lines(after);
        Patch<String> patch = DiffUtils.diff(a, b);
        if (patch.getDeltas().isEmpty()) {
            return null;
        }
        List<String> unified = UnifiedDiffUtils.generateUnifiedDiff("README (직전)", "README (오늘)", a, patch,
                README_CONTEXT_LINES);
        return String.join("\n", unified);
    }

    /**
     * CHANGELOG에 더해진 줄(새로 들어간 줄과 고쳐진 줄의 새 내용)을 원래 순서대로 돌려준다.
     * 지우기만 했거나 바뀐 것이 없으면 {@code null}.
     */
    static String changelogAdded(String before, String after) {
        Patch<String> patch = DiffUtils.diff(lines(before), lines(after));
        List<String> added = new ArrayList<>();
        for (AbstractDelta<String> delta : patch.getDeltas()) {
            if (delta.getType() == DeltaType.INSERT || delta.getType() == DeltaType.CHANGE) {
                added.addAll(delta.getTarget().getLines());
            }
        }
        String text = String.join("\n", added);
        return text.isBlank() ? null : text;
    }

    private static List<String> lines(String text) {
        return text == null ? List.of() : text.lines().toList();
    }
}
