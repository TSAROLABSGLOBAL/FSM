package com.wfm.integrated.process.orchestration;

import java.util.Locale;

/**
 * Gradual cutover for BPMN as the runtime spine.
 *
 * <ul>
 *   <li>{@code BLUEPRINT} — start BPMN for task lists; skip workers and gateway eval (legacy gates).
 *   <li>{@code HYBRID} — drain service-task workers and evaluate gateways when the process opts in.
 *   <li>{@code FULL} — always drain workers and evaluate exclusive-gateway conditions.
 * </ul>
 */
public enum BpmnOrchestrationMode {
    BLUEPRINT,
    HYBRID,
    FULL;

    public static BpmnOrchestrationMode from(String raw) {
        if (raw == null || raw.isBlank()) {
            return HYBRID;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT).replace('-', '_')) {
            case "blueprint", "legacy", "checklist" -> BLUEPRINT;
            case "full", "engine" -> FULL;
            default -> HYBRID;
        };
    }

    public boolean drainServiceTasks() {
        return this != BLUEPRINT;
    }

    public boolean evaluateGateways(boolean processOptIn) {
        return switch (this) {
            case BLUEPRINT -> false;
            case FULL -> true;
            case HYBRID -> processOptIn;
        };
    }
}
