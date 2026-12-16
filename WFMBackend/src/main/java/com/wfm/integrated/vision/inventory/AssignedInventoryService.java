package com.wfm.integrated.vision.inventory;

import java.util.Map;

public interface AssignedInventoryService {

    Map<String, Object> getAssignment(String taskInstanceId);

    /**
     * Prefer an exact task-instance match, then fall back to the task-definition mock so seeded
     * ONT demo tasks still get serial {@code 41444} even when their runtime id differs from the
     * fixture id in {@code mock-inventory.json}.
     */
    Map<String, Object> getAssignment(String taskInstanceId, String taskDefinitionId);
}
