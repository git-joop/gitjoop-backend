-- BE-019: 외부·AI 글이 들어가는 문자열 칸을 text로 바꾼다 (audit-core C-1, C-9).
-- 미리보기 문구는 길이 제한이 없는 1위 AI hook(DEC-14)이고, 릴리스 태그·이름·주소도 길이를 깃줍이 통제하지
-- 못한다. 값을 자르지 않고 칸만 넓힌다(PostgreSQL에서 varchar(n)과 text는 저장·성능이 같다).
alter table daily_run
    alter column subject type text,
    alter column preheader type text;

alter table release
    alter column tag type text,
    alter column name type text,
    alter column html_url type text;

alter table repo_detail_snapshot
    alter column latest_release_tag type text;

-- 레포 상세 조회 lower(full_name) = lower(:fullName)용 함수 인덱스 (audit-core C-23).
create index ix_repository_full_name_lower on repository (lower(full_name));
