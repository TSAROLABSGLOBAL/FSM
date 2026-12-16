package com.wfm.inventorystub.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Severity of a reported device fault, aligned with typical NMS alarm severities. */
public final class FaultSeverity {

    public static final String CRITICAL = "CRITICAL";
    public static final String MAJOR = "MAJOR";
    public static final String MINOR = "MINOR";
    public static final String WARNING = "WARNING";

    private static final Set<String> ALL =
            new LinkedHashSet<>(List.of(CRITICAL, MAJOR, MINOR, WARNING));

    private FaultSeverity() {
    }

    public static Set<String> all() {
        return Set.copyOf(ALL);
    }

    public static boolean isKnown(String value) {
        return value != null && ALL.contains(normalize(value));
    }

    public static String normalize(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }
}
