package com.gitjoop.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import archexample.view.NestedClassExample;
import archexample.view.ViewServiceExample;
import archexample.view.ok.CardExample;
import archexample.view.ok.KindExample;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;

/** B-14: core.view(하위 패키지 포함)에는 화면·메일 공용 record·enum만 둔다 (DEC-36, gitjoop-docs#155). */
@AnalyzeClasses(packages = "com.gitjoop", importOptions = ImportOption.DoNotIncludeTests.class)
class ViewRulesTest {

    @ArchTest
    static final ArchRule core_view에는_record와_enum만_있다 = onlyRecordsAndEnums("com.gitjoop.core.view");

    @Test
    void view_아래_일반_클래스_예시는_B14에_걸린다() {
        Violations.assertViolates(onlyRecordsAndEnums("archexample.view"), "B-14", ViewServiceExample.class);
    }

    @Test
    void view_아래_record_안의_중첩_일반_클래스도_B14에_걸린다() {
        Violations.assertViolates(onlyRecordsAndEnums("archexample.view"), "B-14", NestedClassExample.Helper.class);
    }

    @Test
    void B14_실패_메시지는_06_B14_형식이다() {
        JavaClasses examples = new ClassFileImporter().importClasses(ViewServiceExample.class);

        assertThatThrownBy(() -> onlyRecordsAndEnums("archexample.view").check(examples))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("[B-14] core.view에는 화면용 record·enum만 둡니다. "
                        + ViewServiceExample.class.getName()
                        + "는 조립·조회·문구·샘플이면 core.digest·core.archive·core.format·core.sample 같은 기능 패키지로 옮기세요."
                        + " (design/06-code-rules.md B-14)");
    }

    @Test
    void view_아래_record와_enum과_컴파일러가_만든_합성_클래스는_B14를_통과한다() {
        JavaClasses examples = new ClassFileImporter().importPackages("archexample.view.ok");

        assertThat(examples.stream().map(JavaClass::getName))
                .contains(CardExample.class.getName(), KindExample.class.getName(), CardExample.class.getName() + "$1");
        onlyRecordsAndEnums("archexample.view").check(examples);
    }

    static ArchRule onlyRecordsAndEnums(String viewPackage) {
        return classes()
                .that()
                .resideInAPackage(viewPackage + "..")
                .and()
                .doNotHaveModifier(JavaModifier.SYNTHETIC)
                .should(beRecordOrEnum());
    }

    private static ArchCondition<JavaClass> beRecordOrEnum() {
        return new ArchCondition<>("be a record or an enum") {
            @Override
            public void check(JavaClass type, ConditionEvents events) {
                if (!type.isRecord() && !type.isEnum()) {
                    events.add(SimpleConditionEvent.violated(
                            type,
                            "[B-14] core.view에는 화면용 record·enum만 둡니다. " + type.getName()
                                    + "는 조립·조회·문구·샘플이면 core.digest·core.archive·core.format·core.sample 같은"
                                    + " 기능 패키지로 옮기세요. (design/06-code-rules.md B-14)"));
                }
            }
        };
    }
}
