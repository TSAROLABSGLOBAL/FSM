package com.wfm.integrated.bpmn.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record BpmnCancelRequest(String reason, @JsonProperty("tenant_id") String tenantId) {}
