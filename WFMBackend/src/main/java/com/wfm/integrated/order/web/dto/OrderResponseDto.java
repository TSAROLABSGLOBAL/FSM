package com.wfm.integrated.order.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrderResponseDto(
        String id,
        @JsonProperty("tenant_id") String tenantId,
        @JsonProperty("external_id") String externalId,
        String source,
        Map<String, Object> payload,
        @JsonProperty("raw_payload") String rawPayload,
        @JsonProperty("payload_type") String payloadType,
        String priority,
        String description,
        @JsonProperty("customer_id") String customerId,
        String status,
        List<String> processes,
        @JsonProperty("process_instances") List<Map<String, Object>> processInstances,
        @JsonProperty("identified_processes") List<Map<String, Object>> identifiedProcesses,
        @JsonProperty("identified_tasks") List<Map<String, Object>> identifiedTasks,
        @JsonProperty("total_tasks") int totalTasks,
        @JsonProperty("completed_tasks") int completedTasks,
        @JsonProperty("response_data") Map<String, Object> responseData,
        @JsonProperty("created_at") Instant createdAt,
        @JsonProperty("updated_at") Instant updatedAt,
        @JsonProperty("created_by") String createdBy,
        @JsonProperty("updated_by") String updatedBy,
        @JsonProperty("operational_phase") String operationalPhase) {}
