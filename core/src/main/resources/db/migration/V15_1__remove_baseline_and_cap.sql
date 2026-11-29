-- BE-015: 첫날 기준선(BASELINE)과 전체 소개 상한(CAP_EXCEEDED) 폐기 (#41, F-017·F-020 폐기)
-- 머지된 코드는 BASELINE 상태·CAP_EXCEEDED 사유를 운영 DB에 쓴 적이 없다(스케줄러 BE-012 전, 탑10만으로는 상한에 닿지 않음).

alter table daily_run drop constraint ck_daily_run_status;
alter table daily_run add constraint ck_daily_run_status check (status in (
    'COLLECTING', 'COLLECT_FAILED', 'MISSED', 'SELECTING', 'FETCHING_DETAIL',
    'ANALYZING', 'READY', 'SENDING', 'SENT', 'SEND_MISSED'));

alter table introduction drop constraint ck_introduction_short_reason;
alter table introduction add constraint ck_introduction_short_reason check (short_reason in (
    'DETAIL_FAILED', 'AI_FAILED', 'DEADLINE_PASSED', 'COST_LIMIT'));
