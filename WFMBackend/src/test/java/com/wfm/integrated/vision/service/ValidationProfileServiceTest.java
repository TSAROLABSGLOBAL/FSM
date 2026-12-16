package com.wfm.integrated.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.vision.inventory.AssignedInventoryService;
import com.wfm.integrated.vision.support.VisionTaskSupport;
import com.wfm.integrated.vision.web.dto.RequiredPhotoDto;
import com.wfm.integrated.vision.web.dto.ValidationProfileResponse;
import com.wfm.integrated.vision.web.dto.ValidationRuleDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ValidationProfileServiceTest {

    private static final String ONT_TASK_ID = "7ff4f6e53261782ba341ff25";

    @Mock
    private VisionTaskSupport visionTaskSupport;

    @Mock
    private VisionConfigService visionConfigService;

    @Mock
    private AssignedInventoryService assignedInventoryService;

    private ValidationProfileService validationProfileService;

    @BeforeEach
    void setUp() {
        validationProfileService =
                new ValidationProfileService(visionTaskSupport, visionConfigService, assignedInventoryService);
    }

    @Test
    void getProfile_returnsEmptyProfileWhenTaskNotConfigured() {
        TaskInstanceDocument task = ontTask();
        task.setTaskDefinitionId("unconfigured-task");
        when(visionTaskSupport.requireTask(ONT_TASK_ID, "default")).thenReturn(task);
        when(visionTaskSupport.requireProcessId(task)).thenReturn("fiber_feasibility_check");
        when(visionConfigService.hasValidationProfile("unconfigured-task")).thenReturn(false);
        when(visionConfigService.isDemoMode()).thenReturn(true);

        ValidationProfileResponse profile = validationProfileService.getProfile(ONT_TASK_ID, "default");

        assertThat(profile.taskDefinitionId()).isEqualTo("unconfigured-task");
        assertThat(profile.requiredPhotos()).isEmpty();
        assertThat(profile.validationRules()).isEmpty();
        assertThat(profile.assignedInventory()).isNull();
    }

    @Test
    void getProfile_returnsTypedValidationProfile() {
        TaskInstanceDocument task = ontTask();
        when(visionTaskSupport.requireTask(ONT_TASK_ID, "default")).thenReturn(task);
        when(visionTaskSupport.requireProcessId(task)).thenReturn("fiber_feasibility_check");
        when(visionConfigService.hasValidationProfile("feasibility-step-3")).thenReturn(true);
        when(visionConfigService.isDemoMode()).thenReturn(true);
        when(visionConfigService.getTaskName("feasibility-step-3")).thenReturn("ONT Install & Activation");
        when(visionConfigService.resolveValidationProfileId("feasibility-step-3")).thenReturn(java.util.Optional.of("TASK-1001"));
        when(visionConfigService.getRequiredPhotos("feasibility-step-3"))
                .thenReturn(List.of(
                        new RequiredPhotoDto(1, "ONT_SERIAL_LABEL", "Serial", null, null, null, null),
                        new RequiredPhotoDto(2, "ONT_MOUNTED", "Mounted", null, null, null, null),
                        new RequiredPhotoDto(3, "POWER_METER", "Meter", null, null, null, null),
                        new RequiredPhotoDto(4, "ACTIVATION_SCREEN", "Activation", null, null, null, null)));
        when(visionConfigService.getValidationRulesForTask("feasibility-step-3"))
                .thenReturn(List.of(new ValidationRuleDto(
                        "T3_OCR_SERIAL",
                        "OCR serial",
                        "photo",
                        "ocr",
                        true,
                        true,
                        1,
                        "ONT_SERIAL_LABEL",
                        null,
                        null,
                        Map.of(),
                        null,
                        null)));
        when(assignedInventoryService.getAssignment(ONT_TASK_ID, "feasibility-step-3"))
                .thenReturn(Map.of("requiresInventory", true, "assignedResources", List.of()));
        when(visionConfigService.toAssignedInventoryDto(Map.of("requiresInventory", true, "assignedResources", List.of())))
                .thenReturn(new com.wfm.integrated.vision.web.dto.AssignedInventoryDto(true, null, List.of()));

        ValidationProfileResponse profile = validationProfileService.getProfile(ONT_TASK_ID, "default");

        assertThat(profile.taskInstanceId()).isEqualTo(ONT_TASK_ID);
        assertThat(profile.validationProfileId()).isEqualTo("TASK-1001");
        assertThat(profile.taskDefinitionId()).isEqualTo("feasibility-step-3");
        assertThat(profile.demoMode()).isTrue();
        assertThat(profile.requiredPhotos()).hasSize(4);
        assertThat(profile.validationRules()).hasSize(1);
        assertThat(profile.assignedInventory()).isNotNull();
    }

    private static TaskInstanceDocument ontTask() {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId(ONT_TASK_ID);
        task.setTenantId("default");
        task.setTaskDefinitionId("feasibility-step-3");
        task.setProcessDefinitionKey("fiber_feasibility_check");
        task.setStatus("pending");
        return task;
    }
}
