alter table introduction add column ai_model text;
alter table introduction add column refusal_model text;
alter table introduction add column refusal_category text;
alter table introduction add column refusal_explanation text;
alter table repo_description_call add column refusal_category text;
alter table repo_description_call add column refusal_explanation text;
alter table repo_description_call add column fallback boolean not null default false;
