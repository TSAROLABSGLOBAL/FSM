package com.wfm.integrated.integration.tmf697;

import com.wfm.integrated.process.phase.OperationalPhaseMapper;
import java.util.Locale;
import java.util.Map;

public final class Tmf697StateMapper {

    private static final Map<String, String> INTERNAL_TO_TMF =
            Map.of(
                    "pending", "acknowledged",
                    "in_progress", "inProgress",
                    "completed", "completed",
                    "failed", "failed",
                    "cancelled", "cancelled");

    private static final Map<String, String> TMF_TO_INTERNAL =
            Map.of(
                    "acknowledged", "pending",
                    "inProgress", "in_progress",
                    "completed", "completed",
                    "failed", "failed",
                    "cancelled", "cancelled");

    private Tmf697StateMapper() {}

    /**
     * Maps an internal order/task status <em>or</em> operational phase to a TMF697 work-order state.
     * Operational phases collapse to the coarse CRM vocabulary (acknowledged / inProgress / …).
     */
    public static String toTmfState(String internalStatusOrPhase) {
        if (internalStatusOrPhase == null || internalStatusOrPhase.isBlank()) {
            return "acknowledged";
        }
        String key = internalStatusOrPhase.trim().toLowerCase(Locale.ROOT);
        String fromPhase = OperationalPhaseMapper.toTmfState(key);
        if (fromPhase != null) {
            return fromPhase;
        }
        return INTERNAL_TO_TMF.getOrDefault(key, internalStatusOrPhase);
    }

    public static String toInternalState(String tmfState) {
        if (tmfState == null || tmfState.isBlank()) {
            return "pending";
        }
        return TMF_TO_INTERNAL.getOrDefault(tmfState, tmfState);
    }
}
