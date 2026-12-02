-- BE-031: 새 운영자 알림(ALL_SHORT, STEP_FAILED:{상태})의 하루 1통 기록 (DEC-26, 02-architecture.md §2.4·§4.1).
-- 먼저 기록·커밋하고(이미 있으면 보내지 않음) 디스코드로 보낸다. 보내기에 실패해도 행은 남아 다시 보내지 않는다.
create table run_alert (
    run_id     bigint      not null references daily_run (id) on delete cascade,
    alert_key  varchar(50) not null,
    alerted_at timestamptz not null,
    primary key (run_id, alert_key)
);
