package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.detail.DetailStep;
import com.gitjoop.batch.send.SendStep;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * BE-028 수용 기준을 batch main 소스에서 확인한다(02-architecture.md §2.3, §3 조회의 자리, §4.3 클래스 이름 사슬 형식).
 * 테스트는 batch 모듈 폴더에서 돈다(Gradle 기본).
 */
class BatchCodeRulesTest {

    static final Path MAIN = Path.of("src/main/java/com/gitjoop/batch");

    @Test
    void select_schedule_detail_collect_패키지에_EntityManager로_만든_JPQL이_없다() {
        assertThat(MAIN).isDirectory();
        for (String pkg : List.of("select", "schedule", "detail", "collect")) {
            for (Path file : javaFiles(MAIN.resolve(pkg))) {
                assertThat(read(file))
                        .as(file.toString())
                        .doesNotContain("createQuery(")
                        .doesNotContain("createNativeQuery(")
                        .doesNotContain("createNamedQuery(");
            }
        }
    }

    @Test
    void 클래스_이름_사슬_복사본이_없다() {
        assertThat(javaFiles(MAIN))
                .isNotEmpty()
                .allSatisfy(file ->
                        assertThat(read(file)).as(file.toString()).doesNotContain("static String describe(Throwable"));
    }

    @Test
    void 단계_인터페이스_run이_CancellationException을_선언한다() throws NoSuchMethodException {
        for (Class<?> step : List.of(CollectStep.class, DetailStep.class, AnalyzeStep.class, SendStep.class)) {
            assertThat(step.getMethod("run", long.class).getExceptionTypes())
                    .as(step.getName())
                    .contains(CancellationException.class);
        }
    }

    private static List<Path> javaFiles(Path dir) {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(f -> f.toString().endsWith(".java")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
