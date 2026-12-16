package com.wfm.integrated.inventory;

import java.util.Locale;
import java.util.Set;

/** Custody lifecycle events for a reserved asset line. */
public final class CustodyEventType {

    public static final String ISSUED = "issued";
    public static final String COLLECTED = "collected";
    public static final String RETURNED = "returned";
    public static final String INSTALLED = "installed";
    public static final String UNAVAILABLE = "unavailable";
    /** Faulty in-situ CPE recovered and returned for RMA / scrap (replacement flow). */
    public static final String FAULTY_RETURNED = "faulty_returned";

    private static final Set<String> ALL =
            Set.of(ISSUED, COLLECTED, RETURNED, INSTALLED, UNAVAILABLE, FAULTY_RETURNED);

    private CustodyEventType() {}

    public static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isKnown(String value) {
        String n = normalize(value);
        return n != null && ALL.contains(n);
    }
}
