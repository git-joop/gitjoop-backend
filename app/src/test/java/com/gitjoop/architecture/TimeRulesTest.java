package com.gitjoop.architecture;

import static com.gitjoop.architecture.Violations.assertPasses;
import static com.gitjoop.architecture.Violations.assertViolates;
import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.belongToAnyOf;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.nameStartingWith;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.gitjoop.architecture.examples.ClockReadingExamples;
import com.gitjoop.batch.send.Pauser;
import com.gitjoop.core.config.CoreConfiguration;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.time.Clock;
import java.util.Date;
import org.junit.jupiter.api.Test;

/** B-1: 지금 시각은 주입된 Clock에서 Asia/Seoul로만 읽는다 (design/06-code-rules.md B-1). */
@AnalyzeClasses(packages = "com.gitjoop", importOptions = ImportOption.DoNotIncludeTests.class)
class TimeRulesTest {

    static final String B1 = "[B-1] 지금 시각은 주입된 Clock에서 Asia/Seoul로 읽습니다."
            + " LocalDate.now(…) 대신 LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE)을 쓰세요."
            + " (design/06-code-rules.md B-1)";

    @ArchTest
    static final ArchRule no_java_time_now = noClasses()
            .should()
            .callMethodWhere(target(name("now")).and(target(owner(resideInAPackage("java.time")))))
            .because(B1);

    @ArchTest
    static final ArchRule no_system_current_time_millis =
            noClasses().should().callMethod(System.class, "currentTimeMillis").because(B1);

    @ArchTest
    static final ArchRule no_new_date_without_arguments =
            noClasses().should().callConstructor(Date.class).because(B1);

    @ArchTest
    static final ArchRule system_clock_only_in_core_configuration = noClasses()
            .that(not(belongToAnyOf(CoreConfiguration.class)))
            .should()
            .callMethodWhere(target(nameStartingWith("system")).and(target(owner(belongToAnyOf(Clock.class)))))
            .because(B1);

    @ArchTest
    static final ArchRule nano_time_and_sleep_only_in_pauser = noClasses()
            .that(not(belongToAnyOf(Pauser.class)))
            .should()
            .callMethod(System.class, "nanoTime")
            .orShould()
            .callMethodWhere(target(name("sleep")).and(target(owner(belongToAnyOf(Thread.class)))))
            .because(B1);

    @Test
    void 인자_없는_now는_B1에_걸린다() {
        assertViolates(no_java_time_now, "B-1", ClockReadingExamples.NowWithoutClock.class);
    }

    @Test
    void now_Clock도_B1에_걸린다() {
        assertViolates(no_java_time_now, "B-1", ClockReadingExamples.NowWithClock.class);
    }

    @Test
    void Instant_now도_B1에_걸린다() {
        assertViolates(no_java_time_now, "B-1", ClockReadingExamples.InstantNow.class);
    }

    @Test
    void ofInstant_모양은_B1을_통과한다() {
        assertPasses(no_java_time_now, ClockReadingExamples.OfInstant.class);
    }

    @Test
    void currentTimeMillis는_B1에_걸린다() {
        assertViolates(no_system_current_time_millis, "B-1", ClockReadingExamples.CurrentTimeMillis.class);
    }

    @Test
    void 인자_없는_new_Date는_B1에_걸린다() {
        assertViolates(no_new_date_without_arguments, "B-1", ClockReadingExamples.NewDate.class);
    }

    @Test
    void CoreConfiguration_밖의_Clock_system은_B1에_걸린다() {
        assertViolates(system_clock_only_in_core_configuration, "B-1", ClockReadingExamples.SystemClock.class);
    }

    @Test
    void Pauser_밖의_nanoTime은_B1에_걸린다() {
        assertViolates(nano_time_and_sleep_only_in_pauser, "B-1", ClockReadingExamples.NanoTime.class);
    }

    @Test
    void Pauser_밖의_Thread_sleep은_B1에_걸린다() {
        assertViolates(nano_time_and_sleep_only_in_pauser, "B-1", ClockReadingExamples.Sleep.class);
    }
}
