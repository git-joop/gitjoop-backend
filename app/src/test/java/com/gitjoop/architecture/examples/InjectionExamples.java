package com.gitjoop.architecture.examples;

import jakarta.annotation.Resource;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Autowired;

/** B-3을 일부러 어긴 예시와 지키는 예시. */
public final class InjectionExamples {

    private InjectionExamples() {}

    public static class FieldInjection {
        @Autowired
        Clock clock;
    }

    public static class ResourceInjection {
        @Resource
        Clock clock;
    }

    public static class SetterInjection {
        Clock clock;

        @Autowired
        void setClock(Clock clock) {
            this.clock = clock;
        }
    }

    public static class ConstructorInjection {
        final Clock clock;

        ConstructorInjection() {
            this(Clock.systemUTC());
        }

        @Autowired
        ConstructorInjection(Clock clock) {
            this.clock = clock;
        }
    }
}
