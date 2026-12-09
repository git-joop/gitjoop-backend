package com.gitjoop.architecture;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;

final class Violations {

    private Violations() {}

    static void assertViolates(ArchRule rule, String ruleId, Class<?> example) {
        JavaClasses classes = new ClassFileImporter().importClasses(example);
        assertThatThrownBy(() -> rule.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("was violated")
                .hasMessageContaining("[" + ruleId + "]")
                .hasMessageContaining("(design/06-code-rules.md " + ruleId + ")")
                .hasMessageContaining(example.getName());
    }

    static void assertPasses(ArchRule rule, Class<?> example) {
        rule.allowEmptyShould(true).check(new ClassFileImporter().importClasses(example));
    }
}
