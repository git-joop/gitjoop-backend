create temp table repo_word (seq serial, old text not null, new text not null) on commit drop;

insert into repo_word (old, new) values
    ('이슈 템플릿은 이 레포가 아닌 사용자 자신의 저장소에만', '이슈 템플릿은 이 스킬 모음이 아니라 사용자 자신의 저장소에만'),
    ('이 레포는 오픈소스 기본판이에요', '이 저장소에 있는 것은 오픈소스 기본판이에요'),
    ('이 레포는 무료 로컬판이고', '이 저장소에 있는 것은 무료 로컬판이고'),
    ('새 프롬프트를 올리면 이 레포로 자동 동기화돼요', '새 프롬프트를 올리면 GitHub 저장소로 자동 동기화돼요');

create function pg_temp.to_storage(value text) returns text language plpgsql as $$
declare
    word record;
    result text := value;
begin
    if result is null or result not like '%레포%' then
        return result;
    end if;
    if result is json object or result is json array then
        return (
            select string_agg(case when m[1] is null then m[2] else pg_temp.to_storage(m[1]) end, '' order by n)
            from regexp_matches(result,
                '("(?:[^"\\]|\\.)*")|("type"\s*:\s*"code"\s*,\s*"text"\s*:\s*"(?:[^"\\]|\\.)*"|"text"\s*:\s*"(?:[^"\\]|\\.)*"\s*,\s*"type"\s*:\s*"code"|[^"]+)',
                'g') with ordinality as found(m, n));
    end if;
    for word in select old, new from repo_word order by seq loop
        result := replace(result, word.old, word.new);
    end loop;
    return (
        select string_agg(case when m[1] in ('레포', '레포지토리', '레포지터리') then '저장소' else m[1] end, '' order by n)
        from regexp_matches(result,
            '`[^`]+`|https?://[^[:space:]"\\]+|모노레포|멀티레포|폴리레포|레포트|레포츠|레포지토리|레포지터리|레포|.',
            'g') with ordinality as found(m, n));
end $$;
