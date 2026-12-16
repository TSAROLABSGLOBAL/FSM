package com.wfm.integrated.bpmn.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

public record BpmnStartResponse(
        @JsonProperty("execution_id") String executionId, List<Map<String, Object>> tasks) {}
