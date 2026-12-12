package com.gitjoop.architecture;

import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

import archexample.cycle.alpha.AlphaExample;
import archexample.cycle.beta.BetaExample;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.EvaluationResult;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** B-13: 모듈 안 기능 패키지(com.gitjoop.{모듈}.{기능}) 사이에 순환 의존을 두지 않는다 (DEC-36, gitjoop-docs#155). */
@AnalyzeClasses(packages = "com.gitjoop", importOptions = ImportOption.DoNotIncludeTests.class)
class PackageCycleRulesTest {

    static final String HOW_TO_FIX = "공통 값은 쓰는 쪽 패키지로, 포트 계약 값은 port로 옮겨 한 방향으로 만드세요. (design/06-code-rules.md B-13)";

    private static final Pattern CYCLE =
            Pattern.compile("Cycle detected: (.*?)(\\n\\s*1\\. Dependencies.*)?$", Pattern.DOTALL);
    private static final Pattern SLICE = Pattern.compile("([^:\\s]+):([^\\s]+)");

    @ArchTest
    static void 모듈_안_기능_패키지_사이에_순환이_없다(JavaClasses classes) {
        assertThat(cycleViolations("com.gitjoop", classes)).isEmpty();
    }

    @Test
    void 서로_import하는_예시_패키지는_B13에_걸린다() {
        JavaClasses examples = new ClassFileImporter().importClasses(AlphaExample.class, BetaExample.class);

        List<String> violations = cycleViolations("archexample", examples);

        assertThat(violations)
                .singleElement()
                .asString()
                .startsWith("[B-13] cycle의 기능 패키지 사이에 순환 의존이 있습니다(alpha → beta → alpha). " + HOW_TO_FIX + "\n")
                .contains(AlphaExample.class.getName(), BetaExample.class.getName());
    }

    @Test
    void 한_방향_예시_패키지는_B13을_통과한다() {
        JavaClasses examples = new ClassFileImporter().importClasses(AlphaExample.class);

        assertThat(cycleViolations("archexample", examples)).isEmpty();
    }

    static List<String> cycleViolations(String prefix, JavaClasses classes) {
        EvaluationResult result = slices().matching(prefix + ".(*).(*)..")
                .namingSlices("$1:$2")
                .should()
                .beFreeOfCycles()
                .evaluate(classes);
        return result.getFailureReport().getDetails().stream()
                .map(PackageCycleRulesTest::message)
                .toList();
    }

    private static String message(String detail) {
        Matcher cycle = CYCLE.matcher(detail);
        if (!cycle.find()) {
            return "[B-13] 기능 패키지 사이에 순환 의존이 있습니다(" + detail + "). " + HOW_TO_FIX;
        }
        String chainText = cycle.group(1);
        String dependencies = cycle.group(2) == null ? "" : cycle.group(2);
        Matcher slice = SLICE.matcher(chainText);
        String module = "";
        StringBuilder chain = new StringBuilder();
        while (slice.find()) {
            module = slice.group(1);
            if (!chain.isEmpty()) {
                chain.append(" → ");
            }
            chain.append(slice.group(2));
        }
        return "[B-13] " + module + "의 기능 패키지 사이에 순환 의존이 있습니다(" + chain + "). " + HOW_TO_FIX + dependencies;
    }
}
