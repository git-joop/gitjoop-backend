alter table repository
    add column github_node_id     text,
    add column stars              integer,
    add column license_spdx       text,
    add column license_name       text,
    add column topics             jsonb,
    add column language           text,
    add column github_description text,
    add column info_date          date,
    add column info_fail_streak   integer not null default 0;
