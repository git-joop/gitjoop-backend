package com.gitjoop.core.testsupport;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * 모듈 경계 확인용 (DEC-18). 지금 모듈의 클래스패스로 Java 소스 한 개를 컴파일해 본다.
 * 테스트 클래스패스에는 Gradle 의존 선언에 넣은 모듈만 있으므로, 넣지 않은 모듈의 클래스를 참조하면 컴파일 오류가 난다.
 * 소스와 클래스 파일을 쓰는 임시 폴더({@code module-boundary*})는 끝나면 지운다 (TE-009).
 */
public final class ModuleBoundaryCompiler {

    /**
     * 컴파일 결과.
     *
     * @param success 컴파일 성공 여부
     * @param diagnostics 컴파일러 메시지
     */
    public record Result(boolean success, String diagnostics) {}

    private ModuleBoundaryCompiler() {}

    public static Result compile(String className, String source) {
        return compile(className, source, Path.of(System.getProperty("java.io.tmpdir")));
    }

    /** @param tempRoot 임시 폴더를 만들 곳. 테스트가 정리 여부를 확인할 때 쓴다 */
    public static Result compile(String className, String source, Path tempRoot) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Path dir = null;
        try {
            dir = Files.createTempDirectory(tempRoot, "module-boundary");
            Path file = dir.resolve(className + ".java");
            Files.writeString(file, source);
            StringWriter out = new StringWriter();
            try (StandardJavaFileManager fm = compiler.getStandardFileManager(null, null, null)) {
                Iterable<? extends JavaFileObject> units = fm.getJavaFileObjects(file);
                List<String> options = List.of(
                        "-classpath", System.getProperty("java.class.path"), "-d", dir.toString(), "-proc:none");
                boolean ok =
                        compiler.getTask(out, fm, null, options, null, units).call();
                return new Result(ok, out.toString());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            if (dir != null) {
                deleteRecursively(dir);
            }
        }
    }

    private static void deleteRecursively(Path dir) {
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
