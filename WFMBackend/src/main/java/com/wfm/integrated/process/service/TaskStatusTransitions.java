package com.wfm.integrated.process.service;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import java.util.Map;
import java.util.Set;

/**
 * Field-execution status transitions for technician task lifecycle.
 *
 * <p>Supports the FSM sequence vocabulary {@code traveling → arrived → in_progress → on_hold →
 * completed} while remaining backward-compatible with clients that jump from {@code
 * assigned}/{@code accepted} directly to {@code in_progress}.
 */
public final class TaskStatusTransitions {

    /** Statuses that participate in the field-execution transition graph. */
    public static final Set<String> FIELD_STATUSES =
            Set.of(
                    "assigned",
                    "accepted",
                    "traveling",
                    "arrived",
                    "in_progress",
                    "on_hold",
                    "unassigned",
                    "completed",
                    "rejected",
                    "cancelled",
                    "failed",
                    "waived");

    private static final Map<String, Set<String>> ALLOWED =
            Map.ofEntries(
                    Map.entry(
                            "assigned",
                            Set.of(
                                    "assigned",
                                    "accepted",
                                    "traveling",
                                    "arrived",
                                    "in_progress",
                                    "rejected",
                                    "cancelled",
                                    "unassigned",
                                    "waived")),
                    Map.entry(
                            "accepted",
                            Set.of(
                                    "accepted",
                                    "traveling",
                                    "arrived",
                                    "in_progress",
                                    "on_hold",
                                    "rejected",
                                    "cancelled",
                                    "unassigned",
                                    "waived")),
                    Map.entry(
                            "unassigned",
                            Set.of("unassigned", "assigned", "cancelled", "waived")),
                    Map.entry(
                            "traveling",
                            Set.of(
                                    "traveling",
                                    "arrived",
                                    "in_progress",
                                    "on_hold",
                                    "rejected",
                                    "cancelled",
                                    "waived")),
                    Map.entry(
                            "arrived",
                            Set.of(
                                    "arrived",
                                    "in_progress",
                                    "on_hold",
                                    "rejected",
                                    "cancelled",
                                    "waived")),
                    Map.entry(
                            "in_progress",
                            Set.of("in_progress", "on_hold", "completed", "cancelled", "waived")),
                    Map.entry(
                            "on_hold",
                            Set.of(
                                    "on_hold",
                                    "in_progress",
                                    "traveling",
                                    "arrived",
                                    "completed",
                                    "cancelled",
                                    "waived")),
                    Map.entry("completed", Set.of("in_progress")),
                    Map.entry("rejected", Set.of("unassigned", "assigned")),
                    Map.entry("cancelled", Set.of()),
                    Map.entry("failed", Set.of()),
                    Map.entry("waived", Set.of()));

    private TaskStatusTransitions() {}

    public static String normalize(String status) {
        return status == null ? "" : status.trim().toLowerCase();
    }

    /**
     * Validates a status change. Non-field statuses (e.g. {@code pending}, {@code ready}) remain
     * unrestricted so dispatcher/seed flows keep working.
     */
    public static void validate(String fromStatus, String toStatus) {
        String from = normalize(fromStatus);
        String to = normalize(toStatus);
        if (to.isEmpty() || from.equals(to)) {
            return;
        }
        if (!FIELD_STATUSES.contains(from) || !FIELD_STATUSES.contains(to)) {
            return;
        }
        Set<String> allowed = ALLOWED.getOrDefault(from, Set.of());
        if (!allowed.contains(to)) {
            throw new BusinessRuleViolationException(
                    "Invalid task status transition from '%s' to '%s'".formatted(from, to));
        }
    }

    /** True when the status means the technician has begun field execution. */
    public static boolean isFieldStarted(String status) {
        String s = normalize(status);
        return "traveling".equals(s)
                || "arrived".equals(s)
                || "in_progress".equals(s)
                || "on_hold".equals(s);
    }
}
