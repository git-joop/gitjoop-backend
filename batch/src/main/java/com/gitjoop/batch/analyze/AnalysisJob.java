package com.gitjoop.batch.analyze;

import java.util.Set;

/** 레포 1개의 AI 분석 할 일. 입력은 트랜잭션 안에서 미리 만든다({@link AnalysisInputLoader}). */
record AnalysisJob(long introId, String fullName, LlmRequest request, Set<String> allowedEvidenceIds) {}
