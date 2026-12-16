package com.wfm.integrated.integration.planning;

/**
 * Port for vertical-specific planning systems (telecom network design, facilities work packs, etc.).
 * Core FSM depends only on this interface — never on a vendor product name.
 */
public interface PlanningSystem {

    /** Notify the planner that a work order/task needs planning. */
    void notifyPlanningRequired(PlanningRequest request);
}
