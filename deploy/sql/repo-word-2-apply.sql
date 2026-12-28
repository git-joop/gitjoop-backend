lock table introduction, repo_description in share row exclusive mode;

create temp view repo_word_text as
    select 'introduction' as source, id, col, value
    from introduction, lateral (values ('hook', hook), ('label', label), ('one_liner', one_liner),
        ('easy_explanation', easy_explanation), ('reason', reason), ('detail_doc', detail_doc)) as c(col, value)
    union all
    select 'repo_description', id, col, value
    from repo_description, lateral (values ('summary', summary), ('features', features::text), ('what', what::text),
        ('how', how::text), ('who', who::text), ('change_note', change_note)) as c(col, value);

select '== 바뀔 문장 (앞: 지금, 뒤: 바꾼 뒤)' as step;
select source, id, col, part as before, pg_temp.to_storage(part) as after
from repo_word_text, lateral (
    select value
    where not (value is json object or value is json array)
    union all
    select m[1]
    from regexp_matches(value,
        '"((?:[^"\\]|\\.)*)"|"type"\s*:\s*"code"\s*,\s*"text"\s*:\s*"(?:[^"\\]|\\.)*"|"text"\s*:\s*"(?:[^"\\]|\\.)*"\s*,\s*"type"\s*:\s*"code"',
        'g') as m
    where value is json object or value is json array) as parts(part)
where pg_temp.to_storage(part) <> part
order by source, id, col;

select '== 바꾼 행 수' as step;
update introduction set
    hook = pg_temp.to_storage(hook), label = pg_temp.to_storage(label), one_liner = pg_temp.to_storage(one_liner),
    easy_explanation = pg_temp.to_storage(easy_explanation), reason = pg_temp.to_storage(reason),
    detail_doc = pg_temp.to_storage(detail_doc)
where (hook, label, one_liner, easy_explanation, reason, detail_doc) is distinct from
    (pg_temp.to_storage(hook), pg_temp.to_storage(label), pg_temp.to_storage(one_liner),
     pg_temp.to_storage(easy_explanation), pg_temp.to_storage(reason), pg_temp.to_storage(detail_doc));
update repo_description set
    summary = pg_temp.to_storage(summary), features = pg_temp.to_storage(features::text)::jsonb,
    what = pg_temp.to_storage(what::text)::jsonb, how = pg_temp.to_storage(how::text)::jsonb,
    who = pg_temp.to_storage(who::text)::jsonb, change_note = pg_temp.to_storage(change_note)
where (summary, features::text, what::text, how::text, who::text, change_note) is distinct from
    (pg_temp.to_storage(summary), pg_temp.to_storage(features::text), pg_temp.to_storage(what::text),
     pg_temp.to_storage(how::text), pg_temp.to_storage(who::text), pg_temp.to_storage(change_note));

select '== 형식이 깨진 자세한 분석 (0이어야 함)' as step;
select count(*) from introduction where detail_doc is not null and not (detail_doc is json object);

select '== 남은 레포 ("모노레포"와 명령만 있어야 함)' as step;
select source, id, col, m[1] as text
from repo_word_text, lateral regexp_matches(value, '(.{0,20}레포.{0,20})', 'g') as m
order by source, id, col;

drop view repo_word_text;
