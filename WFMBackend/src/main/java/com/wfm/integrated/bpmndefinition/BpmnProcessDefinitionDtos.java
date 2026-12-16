package com.wfm.integrated.bpmndefinition;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class BpmnProcessDefinitionDtos {

    private BpmnProcessDefinitionDtos() {}

    public record CreateRequest(
            @NotBlank String name,
            String description,
            @NotBlank @JsonProperty("process_key") String processKey,
            @NotBlank @JsonProperty("bpmn_xml") String bpmnXml,
            String version,
            String category,
            List<String> tags,
            Map<String, Object> metadata,
            @JsonProperty("created_by") String createdBy) {}

    public record UpdateRequest(
            String name,
            String description,
            @JsonProperty("bpmn_xml") String bpmnXml,
            String version,
            String category,
            List<String> tags,
            Map<String, Object> metadata,
            String status,
            @JsonProperty("updated_by") String updatedBy) {}

    public record DefinitionResponse(
            String id,
            @JsonProperty("tenant_id") String tenantId,
            String name,
            String description,
            @JsonProperty("process_key") String processKey,
            @JsonProperty("bpmn_xml") String bpmnXml,
            String version,
            String category,
            List<String> tags,
            String status,
            @JsonProperty("parsed_tasks") List<Map<String, Object>> parsedTasks,
            Map<String, Object> metadata,
            Map<String, Object> orchestration,
            @JsonProperty("created_by") String createdBy,
            @JsonProperty("updated_by") String updatedBy,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt) {}

    public record DeployResponse(
            String id,
            String status,
            @JsonProperty("process_key") String processKey,
            @JsonProperty("parsed_tasks") List<Map<String, Object>> parsedTasks,
            String message) {}
}
