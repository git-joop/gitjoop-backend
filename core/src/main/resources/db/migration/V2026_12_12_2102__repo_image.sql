create table repo_image
(
    repo_id      bigint primary key references repository (id),
    bytes        bytea       not null,
    content_type text        not null,
    width        integer     not null,
    height       integer     not null,
    source_url   text        not null,
    content_hash text        not null,
    hidden       boolean     not null default false,
    fetched_at   timestamptz not null
);
