package com.wfm.integrated.process.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class ProcessWebDtos {

    private ProcessWebDtos() {}

    public record ProcessInstanceCreate(
            @NotBlank @JsonProperty("process_id") String processId,
            @NotBlank @JsonProperty("order_id") String orderId,
            @JsonProperty("input_data") Map<String, Object> inputData,
            String priority,
            Map<String, Object> location,
            String status) {}

    public record ProcessInstanceUpdate(
            String status,
            @JsonProperty("current_state") String currentState,
            @JsonProperty("execution_data") Map<String, Object> executionData,
            @JsonProperty("error_message") String errorMessage,
            @JsonProperty("completed_at") Instant completedAt) {}

    public record ProcessInstanceResponse(
            @JsonProperty("_id") String id,
            @JsonProperty("tenant_id") String tenantId,
            @JsonProperty("process_id") String processId,
            @JsonProperty("order_id") String orderId,
            @JsonProperty("input_data") Map<String, Object> inputData,
            String priority,
            String status,
            @JsonProperty("current_state") String currentState,
            @JsonProperty("execution_id") String executionId,
            @JsonProperty("execution_data") Map<String, Object> executionData,
            @JsonProperty("error_message") String errorMessage,
            @JsonProperty("started_at") Instant startedAt,
            @JsonProperty("completed_at") Instant completedAt,
            List<String> tasks,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt,
            @JsonProperty("created_by") String createdBy,
            @JsonProperty("updated_by") String updatedBy) {}

    public record TaskInstanceCreate(
            @NotBlank @JsonProperty("task_definition_id") String taskDefinitionId,
            @NotBlank @JsonProperty("process_instance_id") String processInstanceId,
            @NotBlank @JsonProperty("bpmn_task_id") String bpmnTaskId,
            @NotBlank String name,
            @NotBlank @JsonProperty("task_type") String taskType,
            @JsonProperty("input_data") Map<String, Object> inputData,
            @JsonProperty("required_skills") List<String> requiredSkills,
            @JsonProperty("estimated_duration_minutes") Integer estimatedDurationMinutes,
            String priority,
            Map<String, Object> location,
            String status) {}

    public record TaskInstanceUpdate(
            String status,
            @JsonProperty("assigned_technician_id") String assignedTechnicianId,
            @JsonProperty("assigned_lead_id") String assignedLeadId,
            @JsonProperty("scheduled_start") Instant scheduledStart,
            @JsonProperty("scheduled_end") Instant scheduledEnd,
            @JsonProperty("actual_start") Instant actualStart,
            @JsonProperty("actual_end") Instant actualEnd,
            @JsonProperty("output_data") Map<String, Object> outputData,
            String notes,
            @JsonProperty("error_message") String errorMessage,
            @JsonProperty("assignment_reason") String assignmentReason,
            @JsonProperty("assignment_source") String assignmentSource,
            @JsonProperty("assignment_actor") String assignmentActor,
            @JsonProperty("operational_phase") String operationalPhase) {}

    public record AssignmentEventResponse(
            @JsonProperty("_id") String id,
            @JsonProperty("task_id") String taskId,
            @JsonProperty("from_technician_id") String fromTechnicianId,
            @JsonProperty("to_technician_id") String toTechnicianId,
            String reason,
            String actor,
            String source,
            @JsonProperty("created_at") Instant createdAt) {}

    /**
     * A single inventory (UIM) device assigned to a task, used both as the assign request payload
     * and in task responses. Mirrors the attributes stored in {@code tasks_devices}.
     */
    public record TaskDeviceDto(
            @JsonProperty("inventory_device_id") String inventoryDeviceId,
            String name,
            @JsonProperty("part_number") String partNumber,
            @JsonProperty("serial_number") String serialNumber,
            String manufacturer,
            @JsonProperty("model_number") String modelNumber,
            String category,
            @JsonProperty("equipment_type") String equipmentType,
            @JsonProperty("resource_status") String resourceStatus,
            @JsonProperty("@type") String type,
            Double latitude,
            Double longitude,
            @JsonProperty("postal_code") String postalCode,
            @JsonProperty("country_code") String countryCode,
            /** UIM place (GeographicSite) snapshot captured at assign time. */
            Map<String, Object> place) {}

    /** Request body for assigning one or more inventory devices to a task. */
    public record AssignDevicesRequest(List<TaskDeviceDto> devices) {}

    /**
     * An installed device marked faulty on a task. Used as both the mark-faulty request and the
     * pane response. {@code fault_reason} is one of No Power, No Signal, Hardware Failure,
     * Configuration Issue, or Other (notes required for Other).
     */
    public record FaultyDeviceDto(
            @NotBlank @JsonProperty("inventory_device_id") String inventoryDeviceId,
            String name,
            @JsonProperty("part_number") String partNumber,
            @JsonProperty("serial_number") String serialNumber,
            @JsonProperty("mac_id") String macId,
            @JsonProperty("asset_tag") String assetTag,
            @JsonProperty("model_number") String modelNumber,
            String manufacturer,
            String category,
            @JsonProperty("equipment_type") String equipmentType,
            @JsonProperty("resource_status") String resourceStatus,
            @JsonProperty("lifecycle_sub_state") String lifecycleSubState,
            @JsonProperty("@type") String type,
            @NotBlank @JsonProperty("fault_reason") String faultReason,
            String notes,
            @JsonProperty("created_at") Instant createdAt) {}

    /**
     * A material reserved for a task. {@code status} is RESERVED, CONFIRMED or PARTIALLY_CONFIRMED;
     * {@code available_quantity} is the inventory stock left after the last change.
     */
    public record TaskMaterialDto(
            @JsonProperty("material_id") String materialId,
            @JsonProperty("material_name") String materialName,
            @JsonProperty("pack_size") String packSize,
            String manufacturer,
            String specifications,
            @JsonProperty("reserved_quantity") int reservedQuantity,
            @JsonProperty("confirmed_quantity") int confirmedQuantity,
            @JsonProperty("available_quantity") Integer availableQuantity,
            String status,
            @JsonProperty("reservation_number") String reservationNumber,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt) {}

    public record MaterialQuantityDto(
            @NotBlank @JsonProperty("material_id") String materialId,
            @Positive int quantity) {}

    /** Materials and quantities to reserve, or (for unreserve) the quantities to give back. */
    public record MaterialQuantitiesRequest(@NotEmpty List<@Valid MaterialQuantityDto> materials) {}

    public record TaskInstanceResponse(
            @JsonProperty("_id") String id,
            @JsonProperty("tenant_id") String tenantId,
            @JsonProperty("task_definition_id") String taskDefinitionId,
            @JsonProperty("process_instance_id") String processInstanceId,
            @JsonProperty("bpmn_task_id") String bpmnTaskId,
            String name,
            @JsonProperty("task_type") String taskType,
            @JsonProperty("input_data") Map<String, Object> inputData,
            @JsonProperty("required_skills") List<String> requiredSkills,
            @JsonProperty("estimated_duration_minutes") int estimatedDurationMinutes,
            String priority,
            String status,
            @JsonProperty("assigned_technician_id") String assignedTechnicianId,
            @JsonProperty("assigned_lead_id") String assignedLeadId,
            @JsonProperty("scheduled_start") Instant scheduledStart,
            @JsonProperty("scheduled_end") Instant scheduledEnd,
            @JsonProperty("actual_start") Instant actualStart,
            @JsonProperty("actual_end") Instant actualEnd,
            Map<String, Object> location,
            @JsonProperty("output_data") Map<String, Object> outputData,
            String notes,
            @JsonProperty("error_message") String errorMessage,
            @JsonProperty("order_id") String orderId,
            @JsonProperty("process_definition_key") String processDefinitionKey,
            List<TaskDeviceDto> devices,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt,
            @JsonProperty("technician_name") String technicianName,
            @JsonProperty("technician_email") String technicianEmail,
            @JsonProperty("operational_phase") String operationalPhase,
            /** Optional Task Details pane keys for this task definition, e.g. inventory-device. */
            @JsonProperty("detail_panes") List<String> detailPanes) {}

    public record ProcessExecutionRequest(
            @NotBlank @JsonProperty("process_id") String processId,
            @NotBlank @JsonProperty("order_id") String orderId,
            @JsonProperty("process_definition_id") String processDefinitionId,
            @JsonProperty("input_data") Map<String, Object> inputData,
            String priority,
            @JsonProperty("auto_assign_tasks") boolean autoAssignTasks) {}

    public record ProcessExecutionResponse(
            @JsonProperty("process_instance_id") String processInstanceId,
            @JsonProperty("execution_id") String executionId,
            String status,
            @JsonProperty("created_tasks") List<String> createdTasks,
            String message) {}

    public record SuccessResponse(String message) {}
}
