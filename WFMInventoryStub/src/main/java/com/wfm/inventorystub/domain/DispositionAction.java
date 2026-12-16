package com.wfm.inventorystub.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What happens to a recovered faulty device. Each action drives the resulting lifecycle state —
 * see {@link #resultingLifecycleState(String)}.
 */
public final class DispositionAction {

    /** Returned to the manufacturer under an RMA (requires an RMA number). */
    public static final String RMA = "RMA";
    /** Sent to an internal/third-party repair centre. */
    public static final String REPAIR = "REPAIR";
    /** Written off and destroyed. */
    public static final String SCRAP = "SCRAP";
    /** Tested good and put back into sellable stock. */
    public static final String RESTOCK = "RESTOCK";
    /** Returned to the supplying vendor outside an RMA (e.g. leased kit). */
    public static final String RETURN_TO_VENDOR = "RETURN_TO_VENDOR";

    private static final Set<String> ALL =
            new LinkedHashSet<>(List.of(RMA, REPAIR, SCRAP, RESTOCK, RETURN_TO_VENDOR));

    private DispositionAction() {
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

    /** Lifecycle state a resource lands in once the disposition is recorded. */
    public static String resultingLifecycleState(String action) {
        return switch (normalize(action)) {
            case RMA, RETURN_TO_VENDOR -> LifecycleState.RETURNED;
            case REPAIR -> LifecycleState.IN_REPAIR;
            case SCRAP -> LifecycleState.SCRAPPED;
            case RESTOCK -> LifecycleState.UNAVAILABLE;
            default -> null;
        };
    }
}
