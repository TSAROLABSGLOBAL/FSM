package com.wfm.integrated.integration.planning;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Default adapter: no external planner. Planning is skipped for all activity types. */
public final class NoOpPlanningSystem implements PlanningSystem {

    private static final Logger log = LoggerFactory.getLogger(NoOpPlanningSystem.class);

    @Override
    public void notifyPlanningRequired(PlanningRequest request) {
        log.debug(
                "NoOp planning: skipping notify for task {} workOrder {}",
                request.taskId(),
                request.workOrderId());
    }
}
