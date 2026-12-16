package com.wfm.integrated.bpmn.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/** Result of completing a BPMN task: next active tasks and optional process variables. */
public record BpmnAdvanceResponse(
        @JsonProperty("execution_id") String executionId,
        List<Map<String, Object>> tasks,
        Map<String, Object> variables,
        @JsonProperty("process_completed") boolean processCompleted) {

    public static BpmnAdvanceResponse empty() {
        return new BpmnAdvanceResponse(null, List.of(), Map.of(), false);
    }

    public boolean hasNextTasks() {
        return tasks != null && !tasks.isEmpty();
    }
}
