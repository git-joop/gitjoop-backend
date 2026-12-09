package com.gitjoop.architecture;

import static com.gitjoop.architecture.Violations.assertPasses;
import static com.gitjoop.architecture.Violations.assertViolates;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameEndingWith;
import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.annotatedWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.gitjoop.architecture.examples.InjectionExamples;
import com.gitjoop.architecture.examples.StandardStreamExamples;
import com.gitjoop.batch.archexamples.BatchController;
import com.gitjoop.batch.archexamples.BatchUsingMvc;
import com.gitjoop.core.archexamples.CoreUsingHttp;
import com.gitjoop.web.archexamples.ControllerPuttingEntity;
import com.gitjoop.web.archexamples.WebUsingEntityManager;
import com.gitjoop.web.archexamples.WebUsingRepository;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.GeneralCodingRules;
import org.junit.jupiter.api.Test;

/** B-2·B-3·B-4·FS-2 (design/06-code-rules.md). */
@AnalyzeClasses(packages = "com.gitjoop", importOptions = ImportOption.DoNotIncludeTests.class)
class LayerRulesTest {

    static final String B2 = "[B-2] System.out·printStackTrace 대신 SLF4J 로거를 쓰고, 예외는 LogSafe.describe(e)로 남기세요."
            + " (design/06-code-rules.md B-2)";
    static final String B3 =
            "[B-3] 필드·세터 주입 대신 생성자 주입을 쓰세요. 생성자가 하나면 @Autowired를 붙이지 않습니다." + " (design/06-code-rules.md B-3)";
    static final String B4_FIX = " core의 서비스가 view record를 만들어 넘기게 하세요. (design/06-code-rules.md B-4)";
    static final String FS2 = "[FS-2] 모델에는 core.view의 record만 넣습니다. 엔티티를 넘기지 말고 서비스가 view record를 만들게 하세요."
            + " (design/06-code-rules.md FS-2)";

    private static final String[] INJECTION_ANNOTATIONS = {
        "org.springframework.beans.factory.annotation.Autowired",
        "jakarta.inject.Inject",
        "jakarta.annotation.Resource",
        "javax.inject.Inject",
        "javax.annotation.Resource"
    };
    private static final String CONTROLLER = "org.springframework.stereotype.Controller";
    private static final String CONTROLLER_ADVICE = "org.springframework.web.bind.annotation.ControllerAdvice";
    private static final String ENTITY = "jakarta.persistence.Entity";
    private static final String EMBEDDABLE = "jakarta.persistence.Embeddable";

    @ArchTest
    static final ArchRule no_standard_streams =
            GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS.because(B2);

    @ArchTest
    static final ArchRule no_field_injection = noFields()
            .should()
            .beAnnotatedWith(INJECTION_ANNOTATIONS[0])
            .orShould()
            .beAnnotatedWith(INJECTION_ANNOTATIONS[1])
            .orShould()
            .beAnnotatedWith(INJECTION_ANNOTATIONS[2])
            .orShould()
            .beAnnotatedWith(INJECTION_ANNOTATIONS[3])
            .orShould()
            .beAnnotatedWith(INJECTION_ANNOTATIONS[4])
            .because(B3);

    @ArchTest
    static final ArchRule no_method_injection = noMethods()
            .should()
            .beAnnotatedWith(INJECTION_ANNOTATIONS[0])
            .orShould()
            .beAnnotatedWith(INJECTION_ANNOTATIONS[1])
            .orShould()
            .beAnnotatedWith(INJECTION_ANNOTATIONS[2])
            .orShould()
            .beAnnotatedWith(INJECTION_ANNOTATIONS[3])
            .orShould()
            .beAnnotatedWith(INJECTION_ANNOTATIONS[4])
            .because(B3);

    @ArchTest
    static final ArchRule web_does_not_use_repositories_or_entities = noClasses()
            .that()
            .resideInAPackage("com.gitjoop.web..")
            .should()
            .dependOnClassesThat(simpleNameEndingWith("Repository")
                    .or(assignableTo("jakarta.persistence.EntityManager"))
                    .or(annotatedWith(ENTITY)))
            .because("[B-4] 컨트롤러는 리포지토리·엔티티를 직접 쓰지 않습니다." + B4_FIX);

    @ArchTest
    static final ArchRule core_does_not_use_web = noClasses()
            .that()
            .resideInAPackage("com.gitjoop.core..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "org.springframework.web..",
                    "org.springframework.http..",
                    "org.springframework.ui..",
                    "jakarta.servlet..",
                    "org.thymeleaf..")
            .because("[B-4] core는 Spring MVC·HTTP·서블릿·Thymeleaf에 의존하지 않습니다." + B4_FIX);

    @ArchTest
    static final ArchRule mail_and_batch_do_not_use_mvc = noClasses()
            .that()
            .resideInAnyPackage("com.gitjoop.mail..", "com.gitjoop.batch..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework.web.bind..", "org.springframework.web.servlet..")
            .orShould()
            .beMetaAnnotatedWith(CONTROLLER)
            .because("[B-4] mail·batch는 Spring MVC(web.bind·web.servlet·@Controller)를 쓰지 않습니다." + B4_FIX);

    @ArchTest
    static final ArchRule controllers_only_in_web = classes()
            .that()
            .areMetaAnnotatedWith(CONTROLLER)
            .or()
            .areMetaAnnotatedWith(CONTROLLER_ADVICE)
            .should()
            .resideInAPackage("com.gitjoop.web..")
            .because("[B-4] @Controller·@RestController·@ControllerAdvice는 web 모듈에만 둡니다." + B4_FIX);

    @ArchTest
    static final ArchRule controllers_do_not_touch_entities = noClasses()
            .that()
            .resideInAPackage("com.gitjoop.web..")
            .and()
            .areMetaAnnotatedWith(CONTROLLER)
            .should()
            .dependOnClassesThat(annotatedWith(ENTITY).or(annotatedWith(EMBEDDABLE)))
            .because(FS2);

    @Test
    void System_out은_B2에_걸린다() {
        assertViolates(no_standard_streams, "B-2", StandardStreamExamples.SystemOut.class);
    }

    @Test
    void printStackTrace는_B2에_걸린다() {
        assertViolates(no_standard_streams, "B-2", StandardStreamExamples.PrintStackTrace.class);
    }

    @Test
    void 필드_주입은_B3에_걸린다() {
        assertViolates(no_field_injection, "B-3", InjectionExamples.FieldInjection.class);
    }

    @Test
    void Resource_필드_주입도_B3에_걸린다() {
        assertViolates(no_field_injection, "B-3", InjectionExamples.ResourceInjection.class);
    }

    @Test
    void 세터_주입은_B3에_걸린다() {
        assertViolates(no_method_injection, "B-3", InjectionExamples.SetterInjection.class);
    }

    @Test
    void 생성자의_Autowired는_B3을_통과한다() {
        assertPasses(no_field_injection, InjectionExamples.ConstructorInjection.class);
        assertPasses(no_method_injection, InjectionExamples.ConstructorInjection.class);
    }

    @Test
    void web이_리포지토리를_쓰면_B4에_걸린다() {
        assertViolates(web_does_not_use_repositories_or_entities, "B-4", WebUsingRepository.class);
    }

    @Test
    void web이_EntityManager를_쓰면_B4에_걸린다() {
        assertViolates(web_does_not_use_repositories_or_entities, "B-4", WebUsingEntityManager.class);
    }

    @Test
    void core가_HTTP_코드를_쓰면_B4에_걸린다() {
        assertViolates(core_does_not_use_web, "B-4", CoreUsingHttp.class);
    }

    @Test
    void batch가_Spring_MVC를_쓰면_B4에_걸린다() {
        assertViolates(mail_and_batch_do_not_use_mvc, "B-4", BatchUsingMvc.class);
    }

    @Test
    void web_밖의_컨트롤러는_B4에_걸린다() {
        assertViolates(controllers_only_in_web, "B-4", BatchController.class);
    }

    @Test
    void 컨트롤러가_엔티티를_모델에_넣으면_FS2에_걸린다() {
        assertViolates(controllers_do_not_touch_entities, "FS-2", ControllerPuttingEntity.class);
    }
}
