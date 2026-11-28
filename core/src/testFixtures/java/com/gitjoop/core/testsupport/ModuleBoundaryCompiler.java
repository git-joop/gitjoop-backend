package com.gitjoop.core.testsupport;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * 모듈 경계 확인용 (DEC-18). 지금 모듈의 클래스패스로 Java 소스 한 개를 컴파일해 본다.
 * 테스트 클래스패스에는 Gradle 의존 선언에 넣은 모듈만 있으므로, 넣지 않은 모듈의 클래스를 참조하면 컴파일 오류가 난다.
 */
public final class ModuleBoundaryCompiler {

    /** @param success 컴파일 성공 여부, @param diagnostics 컴파일러 메시지 */
    public record Result(boolean success, String diagnostics) {}

    private ModuleBoundaryCompiler() {}

    public static Result compile(String className, String source) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        try {
            Path dir = Files.createTempDirectory("module-boundary");
            Path file = dir.resolve(className + ".java");
            Files.writeString(file, source);
            StringWriter out = new StringWriter();
            try (StandardJavaFileManager fm = compiler.getStandardFileManager(null, null, null)) {
                Iterable<? extends JavaFileObject> units = fm.getJavaFileObjects(file);
                List<String> options = List.of(
                        "-classpath", System.getProperty("java.class.path"),
                        "-d", dir.toString(), "-proc:none");
                boolean ok = compiler.getTask(out, fm, null, options, null, units).call();
                return new Result(ok, out.toString());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
