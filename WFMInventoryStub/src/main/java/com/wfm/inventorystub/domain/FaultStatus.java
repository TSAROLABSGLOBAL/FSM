package com.wfm.inventorystub.domain;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Fault flag carried by a resource: healthy or currently faulty. */
public final class FaultStatus {

    public static final String NONE = "NONE";
    public static final String FAULTY = "FAULTY";

    private static final Set<String> ALL = new LinkedHashSet<>(Set.of(NONE, FAULTY));

    private FaultStatus() {
    }

    public static Set<String> all() {
        return Set.copyOf(ALL);
    }

    public static boolean isFaulty(String value) {
        return FAULTY.equalsIgnoreCase(normalize(value));
    }

    public static String normalize(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }
}
