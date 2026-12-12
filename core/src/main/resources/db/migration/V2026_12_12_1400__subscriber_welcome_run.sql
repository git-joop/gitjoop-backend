alter table subscriber add column welcome_run_id bigint references daily_run (id);
