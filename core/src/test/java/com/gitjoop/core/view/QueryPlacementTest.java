package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * BE-027 수용 기준 (조회의 자리, 02-architecture.md §3).
 * <ul>
 *   <li>{@code core}의 {@code view}에 {@code createQuery}가 0건이다.</li>
 *   <li>JPQL 문자열을 {@code replace}로 바꿔 다른 쿼리를 만드는 곳이 코드 레포 main·test에 0건이다.</li>
 *   <li>main에서 쓰지 않던 메서드(릴리스 최신순, (날, 레포) 소개 행, 날짜별 발송 행, 3인자 {@code assemble})가 없고,
 *       batch가 쓰는 {@code RepoDetailSnapshotRepository.findByRepoAndRun}은 남아 있다.</li>
 * </ul>
 * 지운 메서드 이름은 이 파일에도 그대로 적지 않는다(코드 레포 전체 검색 0건이 수용 기준).
 */
class QueryPlacementTest {

    private static final Path CORE_MAIN = Path.of("src", "main", "java", "com", "gitjoop", "core");
    private static final List<Path> VIEW_MAIN = Stream.of("view", "digest", "archive", "format", "sample")
            .map(CORE_MAIN::resolve)
            .toList();
    private static final Path REPO_ROOT = Path.of("..");
    private static final List<String> MODULES = List.of("core", "mail", "batch", "web", "app");

    @Test
    void core_view에는_createQuery가_없다() {
        assertThat(VIEW_MAIN.stream().flatMap(dir -> javaFiles(dir).stream()).toList())
                .isNotEmpty()
                .allSatisfy(file -> assertThat(read(file)).as(file.toString()).doesNotContain("createQuery"));
    }

    @Test
    void JPQL_문자열을_replace로_바꿔_쿼리를_만드는_곳이_없다() {
        String rewrite = "replace(\"i" + ".\", \"e" + ".\")";
        List<Path> files = MODULES.stream()
                .map(m -> REPO_ROOT.resolve(m).resolve("src"))
                .filter(Files::isDirectory)
                .flatMap(dir -> javaFiles(dir).stream())
                .toList();
        assertThat(files)
                .isNotEmpty()
                .allSatisfy(file -> assertThat(read(file)).as(file.toString()).doesNotContain(rewrite));
    }

    @Test
    void main에서_쓰지_않던_메서드는_지워졌다() {
        assertThat(methodNames(ReleaseRepository.class)).doesNotContain("findByRepoOrderBy" + "PublishedAtDesc");
        assertThat(methodNames(IntroductionRepository.class)).doesNotContain("findByRun" + "AndRepo");
        assertThat(methodNames(DeliveryRepository.class)).doesNotContain("findBy" + "Run");
        assertThat(Arrays.stream(DigestAssembler.class.getDeclaredMethods())
                        .filter(m -> m.getName().equals("assemble"))
                        .map(Method::getParameterCount))
                .containsExactlyInAnyOrder(4, 5);
    }

    @Test
    void batch가_쓰는_상세_기록_조회는_남아_있다() {
        assertThat(methodNames(RepoDetailSnapshotRepository.class)).contains("findByRepoAndRun");
    }

    private static List<String> methodNames(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods()).map(Method::getName).toList();
    }

    private static List<Path> javaFiles(Path dir) {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(p -> p.toString().endsWith(".java")).toList();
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
