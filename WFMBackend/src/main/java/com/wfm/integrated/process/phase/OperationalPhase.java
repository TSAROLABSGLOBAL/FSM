package com.wfm.integrated.process.phase;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Additive FSM operational lifecycle phase stored beside the public {@code status} field.
 *
 * <p>Field-execution statuses ({@code traveling}, {@code arrived}, …) remain the technician-facing
 * vocabulary. Stub phases ({@code planning_pending}, audit/inventory, …) are advanced by later
 * integration PRs without requiring clients to understand them.
 */
public enum OperationalPhase {
    PLANNING_PENDING("planning_pending"),
    ASSET_RESERVATION_PENDING("asset_reservation_pending"),
    ASSETS_RESERVED("assets_reserved"),
    ASSIGNED("assigned"),
    ACCEPTED("accepted"),
    TRAVELING("traveling"),
    ARRIVED("arrived"),
    IN_PROGRESS("in_progress"),
    ON_HOLD("on_hold"),
    UNASSIGNED("unassigned"),
    EVIDENCE_UPLOADED("evidence_uploaded"),
    AI_AUDIT_PENDING("ai_audit_pending"),
    MANUAL_AUDIT_PENDING("manual_audit_pending"),
    INVENTORY_UPDATE_PENDING("inventory_update_pending"),
    COMPLETED("completed"),
    FAILED("failed"),
    CANCELLED("cancelled"),
    REJECTED("rejected"),
    EXCEPTION("exception");

    private static final Map<String, OperationalPhase> BY_WIRE =
            Arrays.stream(values())
                    .collect(Collectors.toUnmodifiableMap(OperationalPhase::wireValue, Function.identity()));

    private final String wireValue;

    OperationalPhase(String wireValue) {
        this.wireValue = wireValue;
    }

    public String wireValue() {
        return wireValue;
    }

    public static Optional<OperationalPhase> tryParse(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_WIRE.get(value.trim().toLowerCase(Locale.ROOT)));
    }

    public static OperationalPhase parse(String value) {
        return tryParse(value)
                .orElseThrow(
                        () ->
                                new BusinessRuleViolationException(
                                        "Unknown operational_phase '%s'".formatted(value)));
    }

    public static boolean isKnown(String value) {
        return tryParse(value).isPresent();
    }
}
