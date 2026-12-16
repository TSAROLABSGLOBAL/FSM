package com.wfm.inventorystub.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Progress of a recorded disposition (RMA shipment, repair, scrap certificate, restock). */
public final class DispositionStatus {

    public static final String PENDING = "PENDING";
    public static final String IN_TRANSIT = "IN_TRANSIT";
    public static final String RECEIVED = "RECEIVED";
    public static final String COMPLETED = "COMPLETED";
    public static final String REJECTED = "REJECTED";

    private static final Set<String> ALL =
            new LinkedHashSet<>(List.of(PENDING, IN_TRANSIT, RECEIVED, COMPLETED, REJECTED));

    private DispositionStatus() {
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
