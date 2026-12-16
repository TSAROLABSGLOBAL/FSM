package com.wfm.inventorystub.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * UIM resource lifecycle states, extended with the states the faulty-device replacement workflow
 * needs (FAULTY → PENDING_RETURN → RETURNED / IN_REPAIR / SCRAPPED).
 *
 * <p>Unknown values are still accepted by {@code PATCH /resource/{id}} so tenant-specific states
 * keep working; only the terminal states below are enforced as one-way.
 */
public final class LifecycleState {

    public static final String PLANNED = "PLANNED";
    public static final String PENDING_INSTALL = "PENDING_INSTALL";
    public static final String INSTALLED = "INSTALLED";
    public static final String UNAVAILABLE = "UNAVAILABLE";
    /**
     * Confirmed faulty or damaged but still physically at the premise — UIM's "known to be going
     * away but still present" state.
     */
    public static final String PENDING_REMOVE = "PENDING_REMOVE";
    /** In service but reported faulty; still physically at the customer premise. */
    public static final String FAULTY = "FAULTY";
    /** Recovered from site, awaiting a disposition decision. */
    public static final String PENDING_RETURN = "PENDING_RETURN";
    /** Shipped back to the manufacturer/vendor (RMA). */
    public static final String RETURNED = "RETURNED";
    public static final String IN_REPAIR = "IN_REPAIR";
    public static final String REPAIRED = "REPAIRED";
    public static final String SCRAPPED = "SCRAPPED";
    public static final String END_OF_LIFE = "END_OF_LIFE";

    private static final Set<String> ALL = new LinkedHashSet<>(List.of(
            PLANNED, PENDING_INSTALL, INSTALLED, UNAVAILABLE, PENDING_REMOVE, FAULTY,
            PENDING_RETURN, RETURNED, IN_REPAIR, REPAIRED, SCRAPPED, END_OF_LIFE));

    /** States a resource can never leave — the device no longer exists as usable inventory. */
    private static final Set<String> TERMINAL = Set.of(SCRAPPED, END_OF_LIFE);

    private LifecycleState() {
    }

    public static Set<String> all() {
        return Set.copyOf(ALL);
    }

    public static boolean isKnown(String value) {
        return value != null && ALL.contains(normalize(value));
    }

    public static boolean isTerminal(String value) {
        return value != null && TERMINAL.contains(normalize(value));
    }

    public static Set<String> terminalStates() {
        return TERMINAL;
    }

    public static String normalize(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }
}
