package com.gitjoop.architecture;

import static com.gitjoop.architecture.Violations.assertPasses;
import static com.gitjoop.architecture.Violations.assertViolates;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import archexample.query.EntityManagerQueryExample;
import archexample.query.NativeQueryExample;
import archexample.query.ok.LockedFindExample;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.EntityManager;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** B-19: 운영 코드에서 EntityManager로 쿼리를 만들지 않는다. JPQL은 core 리포지토리의 @Query에만 둔다 (design/06-code-rules.md B-19). */
@AnalyzeClasses(
        packages = "com.gitjoop",
        importOptions = {
            ImportOption.DoNotIncludeTests.class,
            UnusedRepositoryMethodRulesTest.DoNotIncludeTestFixtures.class
        })
class QueryRulesTest {

    static final Set<String> QUERY_METHODS = Set.of(
            "createQuery",
            "createNativeQuery",
            "createNamedQuery",
            "createStoredProcedureQuery",
            "createNamedStoredProcedureQuery");

    @ArchTest
    static final ArchRule 운영_코드는_EntityManager로_쿼리를_만들지_않는다 = noEntityManagerQueries();

    @Test
    void createQuery를_부르는_클래스는_B19에_걸린다() {
        assertViolates(noEntityManagerQueries(), "B-19", EntityManagerQueryExample.class);
    }

    @Test
    void createNativeQuery를_부르는_클래스는_B19에_걸린다() {
        assertViolates(noEntityManagerQueries(), "B-19", NativeQueryExample.class);
    }

    @Test
    void B19_실패_메시지는_06_B19_형식이다() {
        assertThatThrownBy(() -> noEntityManagerQueries()
                        .check(new ClassFileImporter().importClasses(EntityManagerQueryExample.class)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("[B-19] " + EntityManagerQueryExample.class.getName()
                        + ".pendingIds에서 EntityManager.createQuery로 쿼리를 만듭니다."
                        + " core 리포지토리의 @Query로 옮기세요(조건부 갱신은 @Modifying, 잠금 읽기는 @Lock)."
                        + " (design/06-code-rules.md B-19)");
    }

    @Test
    void em_find_잠금과_persist_flush만_쓰는_클래스는_B19를_통과한다() {
        assertPasses(noEntityManagerQueries(), LockedFindExample.class);
    }

    static ArchRule noEntityManagerQueries() {
        return classes().should(notCreateEntityManagerQueries());
    }

    private static ArchCondition<JavaClass> notCreateEntityManagerQueries() {
        return new ArchCondition<>("not create queries through EntityManager") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                for (JavaMethodCall call : javaClass.getMethodCallsFromSelf()) {
                    if (QUERY_METHODS.contains(call.getName())
                            && call.getTargetOwner().isAssignableTo(EntityManager.class)) {
                        events.add(SimpleConditionEvent.violated(
                                call,
                                "[B-19] " + javaClass.getName() + "."
                                        + call.getOrigin().getName()
                                        + "에서 EntityManager." + call.getName()
                                        + "로 쿼리를 만듭니다. core 리포지토리의 @Query로 옮기세요(조건부 갱신은 @Modifying, 잠금 읽기는 @Lock)."
                                        + " (design/06-code-rules.md B-19)"));
                    }
                }
            }
        };
    }
}
