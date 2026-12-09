package com.gitjoop.core.testsupport;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 테스트 DB 비우기. 모든 모듈의 테스트가 표를 비울 때 이것을 쓴다 (TE-010, 01-backend-setup.md §7).
 *
 * <p>Flyway가 마이그레이션한 스키마(접속의 현재 스키마)의 표를 모두 읽어, {@code flyway_schema_history}만 빼고
 * 한 번에 비우고 ID를 1부터 다시 시작한다({@code truncate … restart identity cascade}). 표 목록은 처음 비울 때 한 번 읽는다.
 * 테스트마다 비울 표를 따로 적지 않으므로 표가 늘어도 고칠 곳이 없다.
 *
 * <pre>
 * &#64;Autowired JdbcTemplate jdbc;
 *
 * &#64;BeforeEach
 * void clean() {
 *     new DatabaseCleaner(jdbc).clean();
 * }
 * </pre>
 * 테스트 트랜잭션 안에서 부르면 그 트랜잭션 안에서 비운다(같은 {@code DataSource}의 접속을 쓴다).
 */
public final class DatabaseCleaner {

    static final String FLYWAY_HISTORY = "flyway_schema_history";

    private final JdbcTemplate jdbc;
    private volatile List<String> tables;

    public DatabaseCleaner(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    /** {@code flyway_schema_history}를 뺀 모든 표를 비운다. */
    public void clean() {
        List<String> names = tables();
        if (!names.isEmpty()) {
            jdbc.execute(
                    "truncate table " + names.stream().map(t -> "\"" + t + "\"").collect(Collectors.joining(", "))
                            + " restart identity cascade");
        }
    }

    /** 비우는 표 이름(이름순). */
    public List<String> tables() {
        List<String> names = tables;
        if (names == null) {
            names = List.copyOf(jdbc.queryForList("""
                    select table_name from information_schema.tables
                    where table_schema = current_schema() and table_type = 'BASE TABLE'
                      and table_name <> ?
                    order by table_name
                    """, String.class, FLYWAY_HISTORY));
            tables = names;
        }
        return names;
    }
}
