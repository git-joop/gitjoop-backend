package com.gitjoop.batch.analyze;

import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmResponse;
import com.gitjoop.core.intro.IntroVolume;
import java.util.Set;
import org.jspecify.annotations.Nullable;

record AnalysisJob(
        long introId,
        String fullName,
        LlmRequest request,
        Set<String> allowedEvidenceIds,
        boolean hasChanges,
        IntroVolume format,
        @Nullable String label,
        @Nullable String oneLiner) {

    AnalysisJob(long introId, String fullName, LlmRequest request, Set<String> allowedEvidenceIds, boolean hasChanges) {
        this(introId, fullName, request, allowedEvidenceIds, hasChanges, IntroVolume.FULL, null, null);
    }

    boolean returning() {
        return format == IntroVolume.RETURN;
    }

    AnalysisVerdict judge(LlmResponse response) {
        return returning() ? AnalysisVerdict.judgeReturn(response) : AnalysisVerdict.judge(response);
    }
}
