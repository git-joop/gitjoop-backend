package com.gitjoop.core.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Flyway 버전 규칙 (05-tickets.md §3.2): 티켓 번호 버전(V1, V15_1, V16_1) 뒤로 더하는 파일은
 * V{yyyy}_{MM}_{dd}_{HHmm}__{설명}.sql 형식이고, out-of-order는 켜지 않는다(application*.yml에 넣지 않음).
 */
class MigrationNamingTest {

    private static final List<String> LEGACY =
            List.of("V1__init.sql", "V15_1__remove_baseline_and_cap.sql", "V16_1__drop_unused_selection_columns.sql");
    private static final Pattern TIMESTAMP_VERSION = Pattern.compile(
            "V20\\d{2}_(0[1-9]|1[0-2])_(0[1-9]|[12]\\d|3[01])_([01]\\d|2[0-3])[0-5]\\d__[a-z0-9_]+\\.sql");

    @Test
    void 새_마이그레이션_파일_이름은_시각_버전_형식이다() throws IOException {
        Resource[] resources = new PathMatchingResourcePatternResolver().getResources("classpath:db/migration/*.sql");
        List<String> names = Arrays.stream(resources).map(Resource::getFilename).toList();

        assertThat(names).containsAll(LEGACY).contains("V2026_11_30_0031__widen_text_columns.sql");
        assertThat(names)
                .filteredOn(name -> !LEGACY.contains(name))
                .allMatch(name -> TIMESTAMP_VERSION.matcher(name).matches());
    }

    @Test
    void 앱_설정에_out_of_order가_없다() throws IOException {
        // Gradle 테스트의 작업 폴더는 core 모듈이다
        Path appResources = Path.of("..", "app", "src", "main", "resources");
        try (Stream<Path> files = Files.list(appResources)) {
            List<Path> ymls = files.filter(p -> p.getFileName().toString().matches("application.*\\.ya?ml"))
                    .toList();
            assertThat(ymls).isNotEmpty();
            for (Path yml : ymls) {
                assertThat(Files.readString(yml))
                        .doesNotContainIgnoringCase("out-of-order")
                        .doesNotContainIgnoringCase("outOfOrder")
                        .doesNotContainIgnoringCase("out_of_order");
            }
        }
    }
}
