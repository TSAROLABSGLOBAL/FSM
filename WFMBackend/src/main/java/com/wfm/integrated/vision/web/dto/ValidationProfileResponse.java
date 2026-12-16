package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ValidationProfileResponse(
        String taskInstanceId,
        String taskDefinitionId,
        String validationProfileId,
        String taskName,
        String taskStatus,
        String processId,
        boolean demoMode,
        List<RequiredPhotoDto> requiredPhotos,
        List<ValidationRuleDto> validationRules,
        AssignedInventoryDto assignedInventory) {}
