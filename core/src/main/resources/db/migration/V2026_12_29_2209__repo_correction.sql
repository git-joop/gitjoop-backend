create table repo_correction
(
    repo_id       bigint primary key references repository (id),
    category      varchar(30),
    category_date date,
    summary       text,
    summary_date  date,
    constraint ck_repo_correction_category check (category in (
        'AI_LLM', 'DOCS', 'MEDIA', 'DEV_TOOLS', 'AUTOMATION', 'SECURITY', 'COLLAB', 'OTHER')),
    constraint ck_repo_correction_category_date check ((category is null) = (category_date is null)),
    constraint ck_repo_correction_summary_date check ((summary is null) = (summary_date is null)),
    constraint ck_repo_correction_not_empty check (category is not null or summary is not null)
);
