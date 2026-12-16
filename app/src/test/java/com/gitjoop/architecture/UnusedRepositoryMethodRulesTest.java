package com.gitjoop.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import archexample.entity.UnusedSetterEntity;
import archexample.entity.ok.UsedEntity;
import archexample.entity.ok.UsedEntityCaller;
import archexample.repository.UnusedDefaultRepository;
import archexample.repository.UnusedOverloadRepository;
import archexample.repository.UnusedOverloadRepositoryCaller;
import archexample.repository.UnusedQueryRepository;
import archexample.repository.ok.UsedRepository;
import archexample.repository.ok.UsedRepositoryCaller;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.Location;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import java.net.URI;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.data.repository.Repository;

/**
 * B-17: Spring Data Repository 인터페이스가 직접 선언한 메서드와 @Entity 클래스가 직접 선언한 public void 메서드는 운영 코드에서 부르거나 메서드 참조로 써야
 * 한다. 운영 클래스만 읽는다(테스트·testFixtures 뺌, gitjoop-docs#205).
 */
@AnalyzeClasses(
        packages = "com.gitjoop",
        importOptions = {
            ImportOption.DoNotIncludeTests.class,
            UnusedRepositoryMethodRulesTest.DoNotIncludeTestFixtures.class
        })
class UnusedRepositoryMethodRulesTest {

    @ArchTest
    static final ArchRule 리포지토리_메서드는_운영_코드에서_쓰인다 = repositoryMethodsAreUsed();

    @ArchTest
    static final ArchRule 엔티티의_public_void_메서드는_운영_코드에서_쓰인다 = entityMutatorsAreUsed();

    @Test
    void 아무도_부르지_않는_엔티티의_public_void_메서드는_B17에_걸리고_getter는_걸리지_않는다() {
        Violations.assertViolates(entityMutatorsAreUsed(), "B-17", UnusedSetterEntity.class);
        JavaClasses examples = new ClassFileImporter().importClasses(UnusedSetterEntity.class);

        assertThatThrownBy(() -> entityMutatorsAreUsed().check(examples))
                .isInstanceOf(AssertionError.class)
                .hasMessageNotContaining(".getName()를")
                .hasMessageNotContaining(".getId()를");
    }

    @Test
    void B17_엔티티_실패_메시지는_06_B17_엔티티_형식이다() {
        JavaClasses examples = new ClassFileImporter().importClasses(UnusedSetterEntity.class);

        assertThatThrownBy(() -> entityMutatorsAreUsed().check(examples))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("[B-17] " + UnusedSetterEntity.class.getName()
                        + ".setName(String)를 운영 코드에서 부르지 않습니다."
                        + " 테스트 준비용이면 지우고 testFixtures 빌더나 운영 메서드로 준비하세요."
                        + " (design/06-code-rules.md B-17)");
    }

    @Test
    void 다른_클래스가_부르거나_메서드_참조로_쓰는_엔티티_메서드와_getter와_public이_아닌_콜백은_B17을_통과한다() {
        JavaClasses examples = new ClassFileImporter().importClasses(UsedEntity.class, UsedEntityCaller.class);

        entityMutatorsAreUsed().check(examples);
    }

    @Test
    void 다른_클래스가_없으면_통과_예시의_엔티티_변경_메서드도_B17에_걸린다() {
        JavaClasses examples = new ClassFileImporter().importClasses(UsedEntity.class);

        assertThatThrownBy(() -> entityMutatorsAreUsed().check(examples))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(".rename(String)를")
                .hasMessageContaining(".increase(int)를")
                .hasMessageNotContaining(".beforeInsert()를")
                .hasMessageNotContaining(".getCount()를");
    }

    @Test
    void 아무도_부르지_않는_조회_메서드는_B17에_걸린다() {
        Violations.assertViolates(repositoryMethodsAreUsed(), "B-17", UnusedQueryRepository.class);
    }

    @Test
    void 아무도_부르지_않는_default_메서드는_B17에_걸리고_그것이_부르는_조회_메서드는_걸리지_않는다() {
        JavaClasses examples = new ClassFileImporter().importClasses(UnusedDefaultRepository.class);

        assertThatThrownBy(() -> repositoryMethodsAreUsed().check(examples))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("[B-17] " + UnusedDefaultRepository.class.getName() + ".findFirstNobodyCalls()를")
                .hasMessageNotContaining(".findCalledByDefault()를");
    }

    @Test
    void B17_실패_메시지는_06_B17_형식이다() {
        JavaClasses examples = new ClassFileImporter().importClasses(UnusedQueryRepository.class);

        assertThatThrownBy(() -> repositoryMethodsAreUsed().check(examples))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("[B-17] " + UnusedQueryRepository.class.getName()
                        + ".findNobodyCalls()를 운영 코드에서 부르지 않습니다."
                        + " 쓰지 않으면 지우고, 테스트만 쓰면 테스트도 운영 메서드로 바꾸거나 함께 지우세요."
                        + " (design/06-code-rules.md B-17)");
    }

    @Test
    void 다른_클래스가_부르거나_메서드_참조로_쓰거나_default_메서드가_부르는_메서드는_B17을_통과한다() {
        JavaClasses examples = new ClassFileImporter().importClasses(UsedRepository.class, UsedRepositoryCaller.class);

        repositoryMethodsAreUsed().check(examples);
    }

    @Test
    void 다른_클래스가_없으면_통과_예시의_메서드도_B17에_걸린다() {
        JavaClasses examples = new ClassFileImporter().importClasses(UsedRepository.class);

        assertThatThrownBy(() -> repositoryMethodsAreUsed().check(examples))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(".findCalledByOtherClass()를")
                .hasMessageContaining(".findReferenced(long)를")
                .hasMessageContaining(".findAllThroughDefault()를")
                .hasMessageNotContaining(".findCalledByDefault()를");
    }

    @Test
    void 같은_이름의_오버로드는_부르지_않는_쪽만_매개변수와_함께_B17에_걸린다() {
        JavaClasses examples = new ClassFileImporter()
                .importClasses(UnusedOverloadRepository.class, UnusedOverloadRepositoryCaller.class);

        assertThatThrownBy(() -> repositoryMethodsAreUsed().check(examples))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("[B-17] " + UnusedOverloadRepository.class.getName()
                        + ".findByOwnerId(long, Limit)를 운영 코드에서 부르지 않습니다.")
                .hasMessageNotContaining(".findByOwnerId(long)를");
    }

    @Test
    void 읽는_범위는_운영_클래스뿐이라_테스트와_testFixtures에서_부른_것은_세지_않는다() {
        JavaClasses scanned = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .withImportOption(new DoNotIncludeTestFixtures())
                .importPackages("com.gitjoop");

        assertThat(scanned.contain(TrendingEntryRepository.class)).isTrue();
        assertThat(scanned.contain(DatabaseCleaner.class)).isFalse();
        assertThat(scanned.contain(UnusedRepositoryMethodRulesTest.class)).isFalse();
    }

    @Test
    void testFixtures_위치는_클래스_폴더와_jar_모두_빠진다() {
        DoNotIncludeTestFixtures option = new DoNotIncludeTestFixtures();

        assertThat(option.includes(Location.of(URI.create(
                        "file:/repo/core/build/classes/java/testFixtures/com/gitjoop/core/testsupport/X.class"))))
                .isFalse();
        assertThat(
                        option.includes(
                                Location.of(
                                        URI.create(
                                                "jar:file:/repo/core/build/libs/core-test-fixtures.jar!/com/gitjoop/core/testsupport/X.class"))))
                .isFalse();
        assertThat(option.includes(Location.of(
                        URI.create("file:/repo/core/build/classes/java/main/com/gitjoop/core/trending/X.class"))))
                .isTrue();
    }

    static ArchRule repositoryMethodsAreUsed() {
        return methods()
                .that()
                .areDeclaredInClassesThat(springDataRepositoryInterfaces())
                .and()
                .doNotHaveModifier(JavaModifier.SYNTHETIC)
                .should(beUsedOutsideThemselves("쓰지 않으면 지우고, 테스트만 쓰면 테스트도 운영 메서드로 바꾸거나 함께 지우세요."));
    }

    static ArchRule entityMutatorsAreUsed() {
        return methods()
                .that()
                .areDeclaredInClassesThat()
                .areAnnotatedWith(Entity.class)
                .and()
                .arePublic()
                .and()
                .haveRawReturnType(void.class)
                .and()
                .doNotHaveModifier(JavaModifier.SYNTHETIC)
                .should(beUsedOutsideThemselves("테스트 준비용이면 지우고 testFixtures 빌더나 운영 메서드로 준비하세요."));
    }

    private static DescribedPredicate<JavaClass> springDataRepositoryInterfaces() {
        return JavaClass.Predicates.INTERFACES.and(JavaClass.Predicates.assignableTo(Repository.class));
    }

    private static ArchCondition<JavaMethod> beUsedOutsideThemselves(String fix) {
        return new ArchCondition<>("be called or referenced outside themselves") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                boolean used = Stream.concat(method.getCallsOfSelf().stream(), method.getReferencesToSelf().stream())
                        .map(JavaAccess::getOrigin)
                        .anyMatch(origin -> !origin.equals(method));
                if (!used) {
                    events.add(SimpleConditionEvent.violated(
                            method,
                            "[B-17] " + method.getOwner().getName() + "." + method.getName()
                                    + parameterTypes(method)
                                    + "를 운영 코드에서 부르지 않습니다. " + fix
                                    + " (design/06-code-rules.md B-17)"));
                }
            }
        };
    }

    private static String parameterTypes(JavaMethod method) {
        return method.getRawParameterTypes().stream()
                .map(JavaClass::getSimpleName)
                .collect(Collectors.joining(", ", "(", ")"));
    }

    /** testFixtures 클래스(클래스 폴더·jar)를 읽지 않는다. */
    public static final class DoNotIncludeTestFixtures implements ImportOption {

        private static final Pattern TEST_FIXTURES_JAR = Pattern.compile(".*-test-fixtures[^/]*\\.jar.*");

        @Override
        public boolean includes(Location location) {
            return !location.contains("/build/classes/java/testFixtures/") && !location.matches(TEST_FIXTURES_JAR);
        }
    }
}
