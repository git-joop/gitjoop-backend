alter table trending_snapshot
    add column period varchar(10) not null default 'DAILY',
    add constraint ck_trending_snapshot_period check (period in ('DAILY', 'WEEKLY'));

alter table trending_snapshot
    drop constraint uk_trending_snapshot_run,
    add constraint uk_trending_snapshot_run unique (run_id, period);
