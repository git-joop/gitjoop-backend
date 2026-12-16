alter table introduction add column entry_kind varchar(10);
alter table introduction add column streak_start_date date;
alter table introduction add column return_count integer;
alter table introduction add column last_intro_date date;
alter table introduction add column new_release_tag text;

update introduction i
set entry_kind = 'FIRST',
    streak_start_date = r.run_date
from daily_run r
where r.id = i.run_id;

alter table introduction alter column entry_kind set not null;
alter table introduction alter column streak_start_date set not null;
alter table introduction add constraint ck_introduction_entry_kind check (entry_kind in ('FIRST', 'RETURNED', 'STAYING'));

alter table introduction drop constraint ck_introduction_planned_volume;
alter table introduction drop constraint ck_introduction_volume;
alter table introduction drop constraint ck_introduction_final_volume;
alter table introduction drop constraint ck_introduction_analysis_status;
alter table introduction add constraint ck_introduction_planned_volume check (
    planned_volume in ('FULL', 'RETURN', 'LINE', 'SHORT'));
alter table introduction add constraint ck_introduction_volume check (
    volume in ('FULL', 'RETURN', 'LINE', 'SHORT'));
alter table introduction add constraint ck_introduction_final_volume check (
    final_volume in ('FULL', 'RETURN', 'LINE', 'SHORT'));
alter table introduction add constraint ck_introduction_analysis_status check (analysis_status in (
    'NOT_REQUIRED', 'PENDING', 'DONE', 'FAILED', 'DEADLINE_PASSED', 'COST_LIMIT', 'NO_CHANGE'));
