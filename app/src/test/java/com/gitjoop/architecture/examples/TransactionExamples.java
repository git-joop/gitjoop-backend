package com.gitjoop.architecture.examples;

import org.springframework.transaction.annotation.Transactional;

/** B-5를 일부러 어긴 예시와 지키는 예시. */
public final class TransactionExamples {

    private TransactionExamples() {}

    @Transactional(readOnly = true)
    public static class ClassLevel {
        public void read() {}
    }

    public static class PrivateMethod {
        public void read() {
            load();
        }

        @Transactional
        private void load() {}
    }

    public static class PackagePrivateMethod {
        @Transactional
        void load() {}
    }

    public static class JakartaTransactional {
        @jakarta.transaction.Transactional
        public void load() {}
    }

    public static class PublicMethod {
        @Transactional(readOnly = true)
        public void read() {}
    }
}
