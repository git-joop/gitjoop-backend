-- BE-038: 관리 페이지(F-036)가 레포별 AI 원본 출력과 실패 이유를 보여 주도록 저장한다 (02-architecture.md §4.1, §6.5).
-- ai_raw_output: 마지막 AI 응답 본문. ai_failure_reason: AI 실패(AI_FAILED)로 짧은 소개가 된 이유. 이 칸 전의 행은 비어 있다.
alter table introduction add column ai_raw_output text;
alter table introduction add column ai_failure_reason text;
