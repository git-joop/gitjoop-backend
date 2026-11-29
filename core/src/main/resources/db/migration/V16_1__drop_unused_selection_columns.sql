-- BE-016: 탑10 매일 전체 소개(DEC-25, gitjoop-docs#41)로 쓰지 않게 된 선별 칸을 지운다.
-- 지운 값(신규 진입·재등장·연속 탑10·마지막 전체 소개 날짜 등)은 trending_entry·introduction 기록으로
-- 다시 계산할 수 있다 (02-architecture.md §2.6, DEC-25 ②).

-- 변화 소개(CHANGE) 행이 남아 있으면 분량 제약을 바꾸기 전에 짧은 소개로 바꾼다. 변화 소개에는 hook·oneLiner가
-- 없어 전체 소개 카드로는 보여줄 수 없기 때문이다. 정상 흐름에서는 없다(BE-015부터 CHANGE를 만들지 않고,
-- 스케줄러 BE-012 전이라 운영 DB에 쓴 적이 없음).
update introduction set planned_volume = 'SHORT' where planned_volume = 'CHANGE';
update introduction set volume = 'SHORT' where volume = 'CHANGE';
update introduction set final_volume = 'SHORT' where final_volume = 'CHANGE';

alter table introduction drop constraint ck_introduction_planned_volume;
alter table introduction drop constraint ck_introduction_volume;
alter table introduction drop constraint ck_introduction_final_volume;
alter table introduction add constraint ck_introduction_planned_volume check (planned_volume in ('FULL', 'SHORT'));
alter table introduction add constraint ck_introduction_volume check (volume in ('FULL', 'SHORT'));
alter table introduction add constraint ck_introduction_final_volume check (final_volume in ('FULL', 'SHORT'));

alter table introduction drop column is_new_entry;
alter table introduction drop column is_reentry;
alter table introduction drop column already_introduced;
alter table introduction drop column prev_appearance_start;
alter table introduction drop column prev_appearance_end;
alter table introduction drop column prev_best_rank;
alter table introduction drop column top10_streak_days;
alter table introduction drop column change_summary;

alter table repository drop column last_full_intro_date;
