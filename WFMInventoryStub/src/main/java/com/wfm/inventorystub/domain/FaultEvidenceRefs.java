package com.wfm.inventorystub.domain;

import java.util.Arrays;
import java.util.List;

/** Semicolon-separated fault evidence references stored on a resource or audit event. */
public final class FaultEvidenceRefs {

    private FaultEvidenceRefs() {
    }

    public static String join(List<String> refs) {
        if (refs == null || refs.isEmpty()) {
            return null;
        }
        String joined = refs.stream()
                .filter(ref -> ref != null && !ref.isBlank())
                .map(String::trim)
                .reduce((a, b) -> a + ";" + b)
                .orElse(null);
        return joined == null || joined.isBlank() ? null : joined;
    }

    public static List<String> split(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        return Arrays.stream(stored.split(";"))
                .map(String::trim)
                .filter(ref -> !ref.isEmpty())
                .toList();
    }
}
