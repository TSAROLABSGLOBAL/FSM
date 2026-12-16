package com.wfm.integrated.integration.tmf621;

/**
 * Maps FSM/TMF697 work-order states to TMF621 trouble-ticket status values.
 */
public final class Tmf621StateMapper {

    private Tmf621StateMapper() {}

    public static String fromWorkOrderInternalStatus(String internalStatus) {
        if (internalStatus == null || internalStatus.isBlank()) {
            return "acknowledged";
        }
        return switch (internalStatus.toLowerCase()) {
            case "pending", "acknowledged" -> "acknowledged";
            case "in_progress", "inprogress" -> "inProgress";
            case "completed" -> "resolved";
            case "cancelled", "canceled" -> "closed";
            case "failed" -> "held";
            default -> "inProgress";
        };
    }

    public static String fromTmf697State(String tmfState) {
        if (tmfState == null || tmfState.isBlank()) {
            return "acknowledged";
        }
        return switch (tmfState) {
            case "acknowledged" -> "acknowledged";
            case "inProgress" -> "inProgress";
            case "completed" -> "resolved";
            case "cancelled" -> "closed";
            case "failed" -> "held";
            default -> "inProgress";
        };
    }
}
