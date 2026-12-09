package com.gitjoop.core.view.admin;

/**
 * A2 레포 한 행 (F-036).
 *
 * @param rankLabel         "3위"
 * @param anchorId          "owner--name"
 * @param volumeLabel       최종 분량(없으면 현재 분량): "전체 소개" / "짧은 소개"
 * @param shortReasonLabel  "상세 수집 실패" / "AI 실패" / "마감" / "비용 한도". 전체 소개면 null
 * @param shortReasonDetail DETAIL_FAILED면 그날 {@code repo_detail_snapshot.failure_reason}, AI_FAILED면
 *                          {@code ai_failure_reason}. 없으면 null
 * @param analysisStatus    {@code AnalysisStatus} 이름
 * @param aiRawOutput       {@code introduction.ai_raw_output}. 없으면 null
 * @param aiFailureReason   {@code introduction.ai_failure_reason}. 없으면 null
 * @param cost              "$0.31". 비용이 없으면 null
 * @param analyzedAtLabel   "12/3 06:41" (KST). 없으면 null
 * @param inputUrl          /admin/runs/{date}/repos/{owner}/{name}/input
 * @param reanalyzeUrl      /admin/runs/{date}/repos/{owner}/{name}/reanalyze (POST)
 * @param reanalyzable      그날 상태가 SENT·SEND_MISSED이고 그날 상세 수집 성공. 비용·잠금은 POST 때 다시 확인
 */
public record AdminRepoView(
        int rank,
        String rankLabel,
        String fullName,
        String githubUrl,
        String anchorId,
        String volumeLabel,
        String shortReasonLabel,
        String shortReasonDetail,
        String analysisStatus,
        String aiRawOutput,
        String aiFailureReason,
        String cost,
        String analyzedAtLabel,
        String inputUrl,
        String reanalyzeUrl,
        boolean reanalyzable) {}
