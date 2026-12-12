package com.gitjoop.batch.describe;

import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.Patch;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

final class ReadmeChangeJudge {

    static final int CONTEXT_LINES = 2;

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private ReadmeChangeJudge() {}

    enum Action {
        UNCHANGED,
        ALREADY_SEEN,
        REWRITE,
        JUDGE
    }

    record Decision(
            Action action, String readmeHash, @Nullable String diff) {}

    static Decision decide(String baseReadme, String todayReadme, @Nullable String noImpactHash, int maxDiffChars) {
        String today = normalize(todayReadme);
        String hash = sha256Hex(today);
        if (normalize(baseReadme).equals(today)) {
            return new Decision(Action.UNCHANGED, hash, null);
        }
        if (hash.equals(noImpactHash)) {
            return new Decision(Action.ALREADY_SEEN, hash, null);
        }
        String diff = diff(baseReadme, todayReadme);
        List<String> baseLines = significantLines(baseReadme);
        int changed = changedLines(baseLines, significantLines(todayReadme));
        if (changed * 2 >= baseLines.size() || diff.length() > maxDiffChars) {
            return new Decision(Action.REWRITE, hash, diff);
        }
        return new Decision(Action.JUDGE, hash, diff);
    }

    static String normalize(String text) {
        return WHITESPACE.matcher(text).replaceAll(" ").strip();
    }

    static String diff(String before, String after) {
        List<String> a = before.lines().toList();
        List<String> b = after.lines().toList();
        Patch<String> patch = DiffUtils.diff(a, b);
        return String.join(
                "\n",
                UnifiedDiffUtils.generateUnifiedDiff("README (지금 설명의 바탕)", "README (오늘)", a, patch, CONTEXT_LINES));
    }

    static int changedLines(List<String> before, List<String> after) {
        int changed = 0;
        for (AbstractDelta<String> delta : DiffUtils.diff(before, after).getDeltas()) {
            changed += delta.getSource().size() + delta.getTarget().size();
        }
        return changed;
    }

    static List<String> significantLines(String text) {
        return text.lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
    }

    static String sha256Hex(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 쓸 수 없습니다", e);
        }
    }
}
