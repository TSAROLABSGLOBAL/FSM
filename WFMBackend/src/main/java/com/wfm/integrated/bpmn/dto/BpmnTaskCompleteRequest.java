package com.wfm.integrated.bpmn.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

public record BpmnTaskCompleteRequest(
        @JsonProperty("process_instance_id") String processInstanceId,
        @JsonProperty("output_data") Map<String, Object> outputData,
        @JsonProperty("tenant_id") String tenantId,
        @JsonProperty("process_id") String processId) {

    public BpmnTaskCompleteRequest(
            String processInstanceId, Map<String, Object> outputData, String tenantId) {
        this(processInstanceId, outputData, tenantId, null);
    }
}
