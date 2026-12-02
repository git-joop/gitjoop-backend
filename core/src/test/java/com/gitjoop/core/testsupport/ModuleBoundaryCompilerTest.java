package com.gitjoop.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.testsupport.ModuleBoundaryCompiler.Result;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** TE-009 수용 기준: 컴파일이 성공해도 실패해도 {@code module-boundary*} 임시 폴더가 남지 않는다. */
class ModuleBoundaryCompilerTest {

    @TempDir
    Path tempRoot;

    @Test
    void 컴파일이_성공하면_결과를_돌려주고_임시_폴더를_지운다() throws IOException {
        Result result = ModuleBoundaryCompiler.compile("Ok", "class Ok {}", tempRoot);

        assertThat(result.success()).as(result.diagnostics()).isTrue();
        assertThat(entries(tempRoot)).isEmpty();
    }

    @Test
    void 컴파일이_실패해도_임시_폴더를_지운다() throws IOException {
        Result result = ModuleBoundaryCompiler.compile("Broken", "class Broken { no.such.Type field; }", tempRoot);

        assertThat(result.success()).isFalse();
        assertThat(result.diagnostics()).contains("no.such");
        assertThat(entries(tempRoot)).isEmpty();
    }

    private static Stream<Path> entries(Path dir) throws IOException {
        try (Stream<Path> list = Files.list(dir)) {
            return list.toList().stream();
        }
    }
}
