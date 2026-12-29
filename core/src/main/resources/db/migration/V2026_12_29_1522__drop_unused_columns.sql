alter table introduction
    drop column evidence_text,
    drop column is_top10,
    drop column detail;

alter table repo_detail_snapshot
    drop column scope,
    drop column latest_release_tag;
