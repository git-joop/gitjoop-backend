package com.gitjoop.architecture;

import static com.gitjoop.architecture.Violations.assertPasses;
import static com.gitjoop.architecture.Violations.assertViolates;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.gitjoop.architecture.examples.TransactionExamples;
import com.gitjoop.web.archexamples.WebTransaction;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

/** B-5: @Transactional은 서비스·단계·리포지토리의 public 메서드에만 (design/06-code-rules.md B-5). */
@AnalyzeClasses(packages = "com.gitjoop", importOptions = ImportOption.DoNotIncludeTests.class)
class TransactionRulesTest {

    static final String B5 =
            "[B-5] @Transactional은 클래스가 아니라 서비스·단계·리포지토리의 public 메서드에 붙입니다." + " (design/06-code-rules.md B-5)";

    private static final String SPRING_TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional";
    private static final String JAKARTA_TRANSACTIONAL = "jakarta.transaction.Transactional";

    @ArchTest
    static final ArchRule no_class_level_transactional =
            noClasses().should().beAnnotatedWith(SPRING_TRANSACTIONAL).because(B5);

    @ArchTest
    static final ArchRule no_non_public_transactional_methods = noMethods()
            .that()
            .areNotPublic()
            .should()
            .beAnnotatedWith(SPRING_TRANSACTIONAL)
            .because(B5);

    @ArchTest
    static final ArchRule no_transactional_in_web = noClasses()
            .that()
            .resideInAPackage("com.gitjoop.web..")
            .should()
            .dependOnClassesThat()
            .haveFullyQualifiedName(SPRING_TRANSACTIONAL)
            .because(B5);

    @ArchTest
    static final ArchRule no_jakarta_transactional = noClasses()
            .should()
            .dependOnClassesThat()
            .haveFullyQualifiedName(JAKARTA_TRANSACTIONAL)
            .because(B5);

    @Test
    void 클래스의_Transactional은_B5에_걸린다() {
        assertViolates(no_class_level_transactional, "B-5", TransactionExamples.ClassLevel.class);
    }

    @Test
    void private_메서드의_Transactional은_B5에_걸린다() {
        assertViolates(no_non_public_transactional_methods, "B-5", TransactionExamples.PrivateMethod.class);
    }

    @Test
    void 패키지_공개_메서드의_Transactional도_B5에_걸린다() {
        assertViolates(no_non_public_transactional_methods, "B-5", TransactionExamples.PackagePrivateMethod.class);
    }

    @Test
    void web의_Transactional은_B5에_걸린다() {
        assertViolates(no_transactional_in_web, "B-5", WebTransaction.class);
    }

    @Test
    void jakarta_Transactional은_B5에_걸린다() {
        assertViolates(no_jakarta_transactional, "B-5", TransactionExamples.JakartaTransactional.class);
    }

    @Test
    void public_메서드의_Transactional은_B5를_통과한다() {
        assertPasses(no_class_level_transactional, TransactionExamples.PublicMethod.class);
        assertPasses(no_non_public_transactional_methods, TransactionExamples.PublicMethod.class);
    }
}
