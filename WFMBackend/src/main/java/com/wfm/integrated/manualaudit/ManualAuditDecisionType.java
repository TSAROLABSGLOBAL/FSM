package com.wfm.integrated.manualaudit;

import java.util.Locale;
import java.util.Set;

public final class ManualAuditDecisionType {

    public static final String APPROVED = "approved";
    public static final String REJECTED = "rejected";
    public static final String RETAKE_REQUESTED = "retake_requested";

    private static final Set<String> ALL = Set.of(APPROVED, REJECTED, RETAKE_REQUESTED);

    private ManualAuditDecisionType() {}

    public static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toLowerCase(Locale.ROOT).replace('-', '_');
    }

    public static boolean isKnown(String value) {
        String n = normalize(value);
        return n != null && ALL.contains(n);
    }
}
