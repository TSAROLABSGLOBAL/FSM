package com.wfm.integrated.bpmn.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** Correlate a BPMN message catch event and advance the waiting process instance. */
public record BpmnMessageCorrelateRequest(
        @JsonProperty("process_instance_id") String processInstanceId,
        @JsonProperty("execution_id") String executionId,
        @JsonProperty("variables") Map<String, Object> variables,
        @JsonProperty("tenant_id") String tenantId,
        @JsonProperty("process_id") String processId) {}
