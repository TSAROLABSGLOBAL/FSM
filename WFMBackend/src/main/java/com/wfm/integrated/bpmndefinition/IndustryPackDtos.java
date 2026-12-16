package com.wfm.integrated.bpmndefinition;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.DefinitionResponse;
import java.util.List;

public final class IndustryPackDtos {

    private IndustryPackDtos() {}

    public record PackSummary(
            String id,
            String name,
            String description,
            String industry,
            String version,
            boolean available,
            @JsonProperty("process_count") int processCount,
            List<IndustryPackDescriptor.Role> roles) {}

    public record PackDetail(
            String id,
            String name,
            String description,
            String industry,
            String version,
            boolean available,
            List<IndustryPackDescriptor.Role> roles,
            List<PackProcessSummary> processes) {}

    public record PackProcessSummary(
            @JsonProperty("process_key") String processKey,
            String name,
            String description,
            List<String> tags) {}

    public record InstallRequest(
            /** When true, cloned definitions are activated immediately. Default draft. */
            Boolean deploy,
            /** Optional prefix for process keys (e.g. acme_). */
            @JsonProperty("process_key_prefix") String processKeyPrefix,
            @JsonProperty("installed_by") String installedBy) {}

    public record InstallResponse(
            @JsonProperty("pack_id") String packId,
            @JsonProperty("tenant_id") String tenantId,
            @JsonProperty("deployed") boolean deployed,
            @JsonProperty("definitions") List<DefinitionResponse> definitions,
            String message) {}
}
