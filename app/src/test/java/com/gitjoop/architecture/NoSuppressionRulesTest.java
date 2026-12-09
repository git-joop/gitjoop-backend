package com.gitjoop.architecture;

import static com.gitjoop.architecture.Violations.assertViolates;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import archexample.FrozenRuleExample;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

/** G-1: ArchUnit 검사를 FreezingArchRule로 얼려 끄지 않는다. 운영·app 테스트·testFixtures를 모두 읽는다 (gitjoop-docs#135). */
@AnalyzeClasses(packages = "com.gitjoop")
class NoSuppressionRulesTest {

    static final String G1 = "[G-1] 검사를 끄지 않습니다. 코드를 고치거나, 규칙이 맞지 않으면 설계에 이슈로 물으세요." + " (design/06-code-rules.md G-1)";

    @ArchTest
    static final ArchRule no_freezing_arch_rule = noClasses()
            .should()
            .dependOnClassesThat()
            .resideInAPackage("com.tngtech.archunit.library.freeze..")
            .because(G1);

    @Test
    void FreezingArchRule은_G1에_걸린다() {
        assertViolates(no_freezing_arch_rule, "G-1", FrozenRuleExample.class);
    }
}
