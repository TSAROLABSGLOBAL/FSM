package com.wfm.integrated.process.phase;

import java.util.Locale;
import java.util.Map;

/**
 * Maps between operational phase, public task/order {@code status}, and TMF697 CRM state.
 *
 * <p>Unknown phase strings are treated as opaque: clients may ignore them; CRM mapping falls back
 * to the coarse public status when available.
 */
public final class OperationalPhaseMapper {

    private static final Map<String, OperationalPhase> STATUS_TO_PHASE =
            Map.ofEntries(
                    Map.entry("pending", OperationalPhase.PLANNING_PENDING),
                    Map.entry("assigned", OperationalPhase.ASSIGNED),
                    Map.entry("accepted", OperationalPhase.ACCEPTED),
                    Map.entry("traveling", OperationalPhase.TRAVELING),
                    Map.entry("arrived", OperationalPhase.ARRIVED),
                    Map.entry("in_progress", OperationalPhase.IN_PROGRESS),
                    Map.entry("on_hold", OperationalPhase.ON_HOLD),
                    Map.entry("unassigned", OperationalPhase.UNASSIGNED),
                    Map.entry("completed", OperationalPhase.COMPLETED),
                    Map.entry("failed", OperationalPhase.FAILED),
                    Map.entry("cancelled", OperationalPhase.CANCELLED),
                    Map.entry("rejected", OperationalPhase.REJECTED),
                    Map.entry("waived", OperationalPhase.CANCELLED));

    private static final Map<OperationalPhase, String> PHASE_TO_STATUS =
            Map.ofEntries(
                    Map.entry(OperationalPhase.PLANNING_PENDING, "pending"),
                    Map.entry(OperationalPhase.ASSET_RESERVATION_PENDING, "pending"),
                    Map.entry(OperationalPhase.ASSETS_RESERVED, "pending"),
                    Map.entry(OperationalPhase.ASSIGNED, "assigned"),
                    Map.entry(OperationalPhase.ACCEPTED, "accepted"),
                    Map.entry(OperationalPhase.TRAVELING, "traveling"),
                    Map.entry(OperationalPhase.ARRIVED, "arrived"),
                    Map.entry(OperationalPhase.IN_PROGRESS, "in_progress"),
                    Map.entry(OperationalPhase.ON_HOLD, "on_hold"),
                    Map.entry(OperationalPhase.UNASSIGNED, "unassigned"),
                    Map.entry(OperationalPhase.EVIDENCE_UPLOADED, "in_progress"),
                    Map.entry(OperationalPhase.AI_AUDIT_PENDING, "in_progress"),
                    Map.entry(OperationalPhase.MANUAL_AUDIT_PENDING, "in_progress"),
                    Map.entry(OperationalPhase.INVENTORY_UPDATE_PENDING, "in_progress"),
                    Map.entry(OperationalPhase.COMPLETED, "completed"),
                    Map.entry(OperationalPhase.FAILED, "failed"),
                    Map.entry(OperationalPhase.CANCELLED, "cancelled"),
                    Map.entry(OperationalPhase.REJECTED, "rejected"),
                    Map.entry(OperationalPhase.EXCEPTION, "failed"));

    private static final Map<OperationalPhase, String> PHASE_TO_TMF =
            Map.ofEntries(
                    Map.entry(OperationalPhase.PLANNING_PENDING, "acknowledged"),
                    Map.entry(OperationalPhase.ASSET_RESERVATION_PENDING, "acknowledged"),
                    Map.entry(OperationalPhase.ASSETS_RESERVED, "acknowledged"),
                    Map.entry(OperationalPhase.ASSIGNED, "inProgress"),
                    Map.entry(OperationalPhase.ACCEPTED, "inProgress"),
                    Map.entry(OperationalPhase.TRAVELING, "inProgress"),
                    Map.entry(OperationalPhase.ARRIVED, "inProgress"),
                    Map.entry(OperationalPhase.IN_PROGRESS, "inProgress"),
                    Map.entry(OperationalPhase.ON_HOLD, "inProgress"),
                    Map.entry(OperationalPhase.UNASSIGNED, "acknowledged"),
                    Map.entry(OperationalPhase.EVIDENCE_UPLOADED, "inProgress"),
                    Map.entry(OperationalPhase.AI_AUDIT_PENDING, "inProgress"),
                    Map.entry(OperationalPhase.MANUAL_AUDIT_PENDING, "inProgress"),
                    Map.entry(OperationalPhase.INVENTORY_UPDATE_PENDING, "inProgress"),
                    Map.entry(OperationalPhase.COMPLETED, "completed"),
                    Map.entry(OperationalPhase.FAILED, "failed"),
                    Map.entry(OperationalPhase.CANCELLED, "cancelled"),
                    Map.entry(OperationalPhase.REJECTED, "acknowledged"),
                    Map.entry(OperationalPhase.EXCEPTION, "failed"));

    private OperationalPhaseMapper() {}

    public static OperationalPhase fromStatus(String status) {
        if (status == null || status.isBlank()) {
            return OperationalPhase.PLANNING_PENDING;
        }
        String key = status.trim().toLowerCase(Locale.ROOT);
        return STATUS_TO_PHASE.getOrDefault(key, OperationalPhase.PLANNING_PENDING);
    }

    public static String defaultPhaseForStatus(String status) {
        return fromStatus(status).wireValue();
    }

    public static String toPublicStatus(OperationalPhase phase) {
        if (phase == null) {
            return "pending";
        }
        return PHASE_TO_STATUS.getOrDefault(phase, "pending");
    }

    public static String toPublicStatus(String phaseWire) {
        return OperationalPhase.tryParse(phaseWire)
                .map(OperationalPhaseMapper::toPublicStatus)
                .orElseGet(() -> phaseWire == null || phaseWire.isBlank() ? "pending" : phaseWire);
    }

    public static String toTmfState(OperationalPhase phase) {
        if (phase == null) {
            return "acknowledged";
        }
        return PHASE_TO_TMF.getOrDefault(phase, "acknowledged");
    }

    public static String toTmfState(String phaseOrStatus) {
        return OperationalPhase.tryParse(phaseOrStatus)
                .map(OperationalPhaseMapper::toTmfState)
                .orElse(null);
    }

    /**
     * Effective phase for API responses: stored value if present, otherwise derived from status.
     * Unknown stored values are returned as-is so older clients can ignore them.
     */
    public static String effectivePhase(String storedPhase, String status) {
        if (storedPhase != null && !storedPhase.isBlank()) {
            return storedPhase.trim().toLowerCase(Locale.ROOT);
        }
        return defaultPhaseForStatus(status);
    }
}
