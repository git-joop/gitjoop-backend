package com.gitjoop.architecture.examples;

/** B-2를 일부러 어긴 예시. */
public final class StandardStreamExamples {

    private StandardStreamExamples() {}

    public static class SystemOut {
        void print(String message) {
            System.out.println(message);
        }
    }

    public static class PrintStackTrace {
        void print(RuntimeException e) {
            e.printStackTrace();
        }
    }
}
