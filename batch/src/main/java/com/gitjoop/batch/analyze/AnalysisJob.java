package com.gitjoop.batch.analyze;

import java.util.Set;

record AnalysisJob(long introId, String fullName, LlmRequest request, Set<String> allowedEvidenceIds) {}
