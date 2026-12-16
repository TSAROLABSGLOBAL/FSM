package com.wfm.integrated.process.service;

import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhaseMapper;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskDeviceDto;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ProcessMapper {

    private ProcessMapper() {}

    static ProcessInstanceResponse toProcessResponse(ProcessInstanceDocument doc, List<String> taskIds) {
        return new ProcessInstanceResponse(
                doc.getId(),
                doc.getTenantId(),
                doc.getProcessId(),
                doc.getOrderId(),
                doc.getInputData(),
                doc.getPriority(),
                doc.getStatus(),
                doc.getCurrentState(),
                doc.getExecutionId(),
                doc.getExecutionData(),
                doc.getErrorMessage(),
                doc.getStartedAt(),
                doc.getCompletedAt(),
                taskIds != null ? taskIds : doc.getTasks(),
                doc.getCreatedAt(),
                doc.getUpdatedAt(),
                doc.getCreatedBy(),
                doc.getUpdatedBy());
    }

    static TaskInstanceResponse toTaskResponse(
            TaskInstanceDocument doc,
            String technicianName,
            String technicianEmail,
            List<TaskDeviceDto> devices,
            List<String> detailPanes) {
        return new TaskInstanceResponse(
                doc.getId(),
                doc.getTenantId(),
                doc.getTaskDefinitionId(),
                doc.getProcessInstanceId(),
                doc.getBpmnTaskId(),
                doc.getName(),
                doc.getTaskType(),
                doc.getInputData(),
                doc.getRequiredSkills(),
                doc.getEstimatedDurationMinutes(),
                doc.getPriority(),
                doc.getStatus(),
                doc.getAssignedTechnicianId(),
                doc.getAssignedLeadId(),
                doc.getScheduledStart(),
                doc.getScheduledEnd(),
                doc.getActualStart(),
                doc.getActualEnd(),
                resolveLocation(doc),
                doc.getOutputData(),
                doc.getNotes(),
                doc.getErrorMessage(),
                doc.getOrderId(),
                doc.getProcessDefinitionKey(),
                devices != null ? devices : List.of(),
                doc.getCreatedAt(),
                doc.getUpdatedAt(),
                technicianName,
                technicianEmail,
                OperationalPhaseMapper.effectivePhase(doc.getOperationalPhase(), doc.getStatus()),
                detailPanes != null ? detailPanes : List.of());
    }

    private static Map<String, Object> resolveLocation(TaskInstanceDocument task) {
        if (task.getLocation() != null && !task.getLocation().isEmpty()) {
            return task.getLocation();
        }
        Object loc = task.getInputData() != null ? task.getInputData().get("location") : null;
        if (loc instanceof Map<?, ?> map) {
            Map<String, Object> out = new HashMap<>();
            map.forEach((k, v) -> out.put(String.valueOf(k), v));
            if (out.get("lat") == null && out.get("latitude") != null) {
                out.put("lat", out.get("latitude"));
            }
            if (out.get("lng") == null && out.get("longitude") != null) {
                out.put("lng", out.get("longitude"));
            }
            return out;
        }
        return Map.of();
    }
}
