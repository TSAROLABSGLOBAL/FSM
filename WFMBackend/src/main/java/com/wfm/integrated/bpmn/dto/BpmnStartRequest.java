package com.wfm.integrated.bpmn.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

public record BpmnStartRequest(
        @JsonProperty("process_instance_id") String processInstanceId,
        @JsonProperty("input_data") Map<String, Object> inputData,
        @JsonProperty("tenant_id") String tenantId) {}
