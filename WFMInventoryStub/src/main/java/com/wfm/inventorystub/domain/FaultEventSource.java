package com.wfm.inventorystub.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Where a fault-history row was written from.
 *
 * <p>{@link #F1} is {@code POST /reportFault}, {@link #F2} is {@code POST /clearFault},
 * {@link #F4_PATCH} is a lifecycle merge-patch, and {@link #PATCH} is a {@code faultStatus}
 * update through {@code PATCH /resource/{id}} (and the typed device paths).
 */
public final class FaultEventSource {

    public static final String F1 = "F1";
    public static final String F2 = "F2";
    public static final String F4_PATCH = "F4/PATCH";
    /** Written when {@code faultStatus} changes through a resource PATCH. */
    public static final String PATCH = "PATCH";

    private static final Set<String> ALL = new LinkedHashSet<>(List.of(F1, F2, F4_PATCH, PATCH));

    private FaultEventSource() {
    }

    public static Set<String> all() {
        return Set.copyOf(ALL);
    }

    public static boolean isKnown(String value) {
        return value != null && ALL.contains(value.trim());
    }
}
