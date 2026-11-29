package com.gitjoop.acceptance.support;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 테스트마다 DB를 비운다. Flyway 기록만 남기고 public 스키마의 모든 테이블을 비우고 ID를 1부터 다시 시작한다. */
public class DatabaseCleaner {

    @Autowired
    private JdbcTemplate jdbc;

    private volatile List<String> tables;

    public void clean() {
        if (tables == null) {
            tables = jdbc.queryForList("""
                    select table_name from information_schema.tables
                    where table_schema = 'public' and table_type = 'BASE TABLE'
                      and table_name <> 'flyway_schema_history'
                    order by table_name
                    """, String.class);
        }
        if (!tables.isEmpty()) {
            jdbc.execute("truncate table " + tables.stream().map(t -> "\"" + t + "\"").collect(Collectors.joining(", "))
                    + " restart identity cascade");
        }
    }
}
