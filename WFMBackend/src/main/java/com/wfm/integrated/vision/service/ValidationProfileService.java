package com.wfm.integrated.vision.service;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.vision.inventory.AssignedInventoryService;
import com.wfm.integrated.vision.support.VisionTaskSupport;
import com.wfm.integrated.vision.web.dto.AssignedInventoryDto;
import com.wfm.integrated.vision.web.dto.ValidationProfileResponse;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class ValidationProfileService {

    private final VisionTaskSupport visionTaskSupport;
    private final VisionConfigService visionConfigService;
    private final AssignedInventoryService assignedInventoryService;

    public ValidationProfileService(
            VisionTaskSupport visionTaskSupport,
            VisionConfigService visionConfigService,
            AssignedInventoryService assignedInventoryService) {
        this.visionTaskSupport = visionTaskSupport;
        this.visionConfigService = visionConfigService;
        this.assignedInventoryService = assignedInventoryService;
    }

    public ValidationProfileResponse getProfile(String taskInstanceId, String tenantId) {
        TaskInstanceDocument task = visionTaskSupport.requireTask(taskInstanceId, tenantId);
        String taskDefinitionId = task.getTaskDefinitionId();
        String processId = visionTaskSupport.requireProcessId(task);

        if (!visionConfigService.hasValidationProfile(taskDefinitionId)) {
            return new ValidationProfileResponse(
                    task.getId(),
                    taskDefinitionId,
                    null,
                    task.getName(),
                    task.getStatus(),
                    processId,
                    visionConfigService.isDemoMode(),
                    List.of(),
                    List.of(),
                    null);
        }

        AssignedInventoryDto inventory = visionConfigService.toAssignedInventoryDto(
                assignedInventoryService.getAssignment(taskInstanceId, taskDefinitionId));
        String taskName = visionConfigService.getTaskName(taskDefinitionId);
        if (taskName == null || taskName.isBlank()) {
            taskName = task.getName();
        }

        String validationProfileId =
                visionConfigService.resolveValidationProfileId(taskDefinitionId).orElse(null);

        return new ValidationProfileResponse(
                task.getId(),
                taskDefinitionId,
                validationProfileId,
                taskName,
                task.getStatus(),
                processId,
                visionConfigService.isDemoMode(),
                visionConfigService.getRequiredPhotos(taskDefinitionId),
                visionConfigService.getValidationRulesForTask(taskDefinitionId),
                inventory);
    }

    public AssignedInventoryDto getAssignedInventory(String taskInstanceId, String tenantId) {
        TaskInstanceDocument task = visionTaskSupport.requireTask(taskInstanceId, tenantId);
        visionTaskSupport.requireProcessId(task);
        visionTaskSupport.ensureVisionEnabled(task.getTaskDefinitionId());

        AssignedInventoryDto inventory = visionConfigService.toAssignedInventoryDto(
                assignedInventoryService.getAssignment(taskInstanceId, task.getTaskDefinitionId()));
        if (inventory == null) {
            return new AssignedInventoryDto(false, null, java.util.List.of());
        }
        return inventory;
    }
}
