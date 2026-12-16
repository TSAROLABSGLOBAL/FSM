package com.wfm.integrated.order.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

public record OrderUpdateRequest(
        String status,
        Map<String, Object> payload,
        String priority,
        String description,
        @JsonProperty("total_tasks") Integer totalTasks,
        @JsonProperty("completed_tasks") Integer completedTasks,
        @JsonProperty("operational_phase") String operationalPhase) {}
