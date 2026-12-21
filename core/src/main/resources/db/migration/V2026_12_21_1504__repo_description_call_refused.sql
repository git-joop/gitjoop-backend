alter table repo_description_call add column refused boolean not null default false;
update repo_description_call set refused = true where refusal_category is not null or refusal_explanation is not null;
