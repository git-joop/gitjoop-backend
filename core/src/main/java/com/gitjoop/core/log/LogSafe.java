package com.gitjoop.core.log;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

public final class LogSafe {

    static final String SEPARATOR = " ← ";

    private LogSafe() {}

    public static String describe(Throwable e) {
        StringBuilder sb = new StringBuilder();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable t = e; t != null && seen.add(t); t = t.getCause()) {
            if (!sb.isEmpty()) {
                sb.append(SEPARATOR);
            }
            sb.append(t.getClass().getSimpleName());
        }
        return sb.toString();
    }
}
