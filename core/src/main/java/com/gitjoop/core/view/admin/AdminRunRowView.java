package com.gitjoop.core.view.admin;

import java.time.LocalDate;
import java.util.List;

/**
 * A1 한 행이자 A2 요약 (F-035, 02-architecture.md §6.5 "조회").
 *
 * @param dateLabel      "12월 3일 (목)"
 * @param url            /admin/runs/2026-12-03
 * @param status         {@code DailyRunStatus} 이름. 행이 없으면 null
 * @param statusLabel    04-ui-design.md §11.3 상태 라벨. 행이 없으면 "기록 없음"
 * @param running        지금 이 날짜 단계가 돌고 있음 ({@code AdminBatchPort.runningDates()})
 * @param collectSummary "성공 (25개)" / "실패: {failure_reason}" / "수집 전"
 * @param fullCount      소개 행의 최종 분량(없으면 현재 분량)이 전체 소개인 개수
 * @param shortCount     소개 행의 최종 분량(없으면 현재 분량)이 짧은 소개인 개수
 * @param shortReasons   "AI 실패 1 · 비용 한도 2". 없으면 null
 * @param aiCost         "$1.23" (소개 행 비용 합, 소수 둘째 자리 반올림). 비용이 없으면 "$0.00"
 * @param sendSummary    "구독자 12통 보냄 · 실패 1" / "미리보기 1통 보냄" / "발송 전". 중단이면 앞에 "중단 · "
 * @param preview        {@code daily_run.preview} (null이면 false)
 * @param alerts         {@code run_alert} 기록 "STEP_FAILED:ANALYZING 06:12"(KST 시:분), 보낸 순
 */
public record AdminRunRowView(
        LocalDate date,
        String dateLabel,
        String url,
        String status,
        String statusLabel,
        boolean running,
        String collectSummary,
        int fullCount,
        int shortCount,
        String shortReasons,
        String aiCost,
        String sendSummary,
        boolean preview,
        List<String> alerts) {}
