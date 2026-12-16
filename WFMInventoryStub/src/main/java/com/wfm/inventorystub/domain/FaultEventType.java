package com.wfm.inventorystub.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Entries written to a resource's fault/replacement history timeline. */
public final class FaultEventType {

    public static final String FAULT_REPORTED = "FAULT_REPORTED";
    public static final String FAULT_CLEARED = "FAULT_CLEARED";
    /** Written on the faulty device when it is swapped out. */
    public static final String REPLACED = "REPLACED";
    /** Written on the replacement device when it takes over. */
    public static final String REPLACEMENT_INSTALLED = "REPLACEMENT_INSTALLED";
    public static final String DISPOSITION_RECORDED = "DISPOSITION_RECORDED";
    public static final String LIFECYCLE_CHANGED = "LIFECYCLE_CHANGED";

    private static final Set<String> ALL = new LinkedHashSet<>(List.of(
            FAULT_REPORTED, FAULT_CLEARED, REPLACED, REPLACEMENT_INSTALLED,
            DISPOSITION_RECORDED, LIFECYCLE_CHANGED));

    private FaultEventType() {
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
