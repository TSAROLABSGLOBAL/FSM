package com.wfm.integrated.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.vision.web.dto.DecisionPolicyDto;
import com.wfm.integrated.vision.config.VisionProperties;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VisionConfigServiceTest {

    private VisionConfigService visionConfigService;

    @BeforeEach
    void setUp() throws Exception {
        visionConfigService = new VisionConfigService(new ObjectMapper(), new VisionProperties(true, "classpath:vision/", null));
        visionConfigService.loadConfigs();
    }

    @Test
    void loadConfigs_hasThreeValidationTasks() {
        assertThat(visionConfigService.countValidationTasks()).isEqualTo(7);
    }

    @Test
    void getRequiredPhotos_leakMitigationHasBeforeAndAfterSlots() {
        assertThat(visionConfigService.resolveValidationProfileId("roofing-temporary-mitigation"))
                .contains("TASK-ROOF-LEAK-MITIGATION");
        assertThat(visionConfigService.resolveValidationProfileId("Task_LeakMitigation"))
                .contains("TASK-ROOF-LEAK-MITIGATION");

        List<com.wfm.integrated.vision.web.dto.RequiredPhotoDto> photos =
                visionConfigService.getRequiredPhotos("Task_LeakMitigation");

        assertThat(photos)
                .extracting(com.wfm.integrated.vision.web.dto.RequiredPhotoDto::photoType)
                .containsExactly("LEAK_DAMAGE_BEFORE", "LEAK_MITIGATION_COMPLETED");
        assertThat(photos.get(0).label()).isEqualTo("Before Repair – Leak/Damage Evidence");
        assertThat(photos.get(1).photoSlot()).isEqualTo(2);
        assertThat(photos.get(1).sampleImage()).isEqualTo("LEAK-04-Mitigation-Completed-After.jpg");
    }

    @Test
    void getValidationRulesForTask_leakMitigationHasQualityAndGpsRules() {
        assertThat(visionConfigService.getValidationRulesForTask("roofing-temporary-mitigation"))
                .extracting(com.wfm.integrated.vision.web.dto.ValidationRuleDto::ruleId)
                .contains("LM_IMG_QUALITY", "META_GPS_GEOFENCE", "LM_DAMAGE_DETECTED", "LM_MITIGATION_COMPLETED")
                .doesNotContain("LM_LEAK_SOURCE_IDENTIFIED", "LM_MITIGATION_IN_PROGRESS");
    }

    @Test
    void getAnalysisStub_leakMitigationPassAndFailStubs() {
        assertThat(visionConfigService.getAnalysisStub("LEAK_DAMAGE_BEFORE").get("damageDetected"))
                .isEqualTo(true);
        assertThat(visionConfigService.getAnalysisStub("LEAK_MITIGATION_COMPLETED", true).get("leakSealed"))
                .isEqualTo(false);
        assertThat(visionConfigService.mockFailMessage("Task_LeakMitigation", 2))
                .startsWith("Completed mitigation not confirmed");
        assertThat(visionConfigService.matchesEvidenceSampleImage(
                        "Task_LeakMitigation",
                        2,
                        "a1b2c3d4-e5f6-7890-abcd-ef1234567890_LEAK-04-Mitigation-Completed-After.jpg"))
                .isTrue();
        assertThat(visionConfigService.matchesEvidenceSampleImage("Task_LeakMitigation", 2, "camera.jpg"))
                .isFalse();
    }

    @Test
    void getRequiredPhotos_minorRepairHasBeforeAndAfterSlots() {
        assertThat(visionConfigService.resolveValidationProfileId("roofing-minor-repair"))
                .contains("TASK-ROOF-MINOR-REPAIR");

        List<com.wfm.integrated.vision.web.dto.RequiredPhotoDto> photos =
                visionConfigService.getRequiredPhotos("roofing-minor-repair");

        assertThat(photos).hasSize(2);
        assertThat(photos.get(0).photoType()).isEqualTo("REPAIR_DAMAGE_BEFORE");
        assertThat(photos.get(0).sampleImage()).isEqualTo("REPAIR-01-Damage-Evidence-Before.jpg");
        assertThat(photos.get(1).photoType()).isEqualTo("REPAIR_COMPLETED_AFTER");
        assertThat(photos.get(1).sampleImage()).isEqualTo("REPAIR-02-Completed-Work-After.jpg");
    }

    @Test
    void getValidationRulesForTask_minorRepairHasQualityAndGpsRules() {
        assertThat(visionConfigService.getValidationRulesForTask("roofing-minor-repair"))
                .extracting(com.wfm.integrated.vision.web.dto.ValidationRuleDto::ruleId)
                .contains("MR_IMG_QUALITY", "META_GPS_GEOFENCE", "MR_DAMAGE_DETECTED", "MR_REPAIR_COMPLETED");
    }

    @Test
    void getAnalysisStub_minorRepairPassAndFailStubs() {
        assertThat(visionConfigService.getAnalysisStub("REPAIR_DAMAGE_BEFORE").get("damageDetected"))
                .isEqualTo(true);
        assertThat(visionConfigService.getAnalysisStub("REPAIR_COMPLETED_AFTER", true).get("damageDetected"))
                .isEqualTo(true);
        assertThat(visionConfigService.mockFailMessage("roofing-minor-repair", 2))
                .startsWith("Completed work not confirmed");
    }

    @Test
    void resolveValidationProfileId_mapsReplacementSteps() {
        assertThat(visionConfigService.resolveValidationProfileId("capture_evidence"))
                .contains("TASK-EQ-REPLACE");
        assertThat(visionConfigService.resolveValidationProfileId("verify_equipment"))
                .contains("TASK-EQ-VERIFY");
    }

    @Test
    void resolveValidationProfileId_mapsProcessStepToCanonicalId() {
        assertThat(visionConfigService.resolveValidationProfileId("feasibility-step-3"))
                .contains("TASK-1001");
        assertThat(visionConfigService.resolveValidationProfileId("TASK-1001"))
                .contains("TASK-1001");
    }

    @Test
    void getRequiredPhotos_ontInstallHasFourSlots() {
        List<com.wfm.integrated.vision.web.dto.RequiredPhotoDto> photos =
                visionConfigService.getRequiredPhotos("feasibility-step-3");

        assertThat(photos).hasSize(4);
        assertThat(photos.get(0).photoType()).isEqualTo("ONT_SERIAL_LABEL");
    }

    @Test
    void getValidationRulesForTask_includesGlobalRules() {
        List<com.wfm.integrated.vision.web.dto.ValidationRuleDto> rules =
                visionConfigService.getValidationRulesForTask("feasibility-step-3");

        assertThat(rules).isNotEmpty();
        assertThat(rules).extracting(com.wfm.integrated.vision.web.dto.ValidationRuleDto::ruleId)
                .contains("META_GPS_GEOFENCE");
    }

    @Test
    void getTaskValidationProfile_ontInstallHasFourPhotos() {
        Map<String, Object> profile = visionConfigService.getTaskValidationProfile("feasibility-step-3");

        assertThat(profile.get("validationProfileId")).isEqualTo("TASK-1001");
        assertThat(profile.get("taskName")).isEqualTo("ONT Install & Activation");
        assertThat((List<?>) profile.get("evidenceGroups")).hasSize(4);
        assertThat((List<?>) profile.get("validationRules")).isNotEmpty();
    }

    @Test
    void getTaskValidationProfile_canonicalIdDirectLookup() {
        Map<String, Object> profile = visionConfigService.getTaskValidationProfile("TASK-1001");

        assertThat(profile.get("validationProfileId")).isEqualTo("TASK-1001");
        assertThat((List<?>) profile.get("evidenceGroups")).hasSize(4);
    }

    @Test
    void getTaskValidationProfile_apiCompatibilityPhotosAlias() {
        Map<String, Object> profile = visionConfigService.getTaskValidationProfile("TASK-1001");
        assertThat((List<?>) profile.get("photos")).hasSize(4);
    }

    @Test
    void getMockAssignment_ontTaskReturnsSerial41444() {
        Map<String, Object> assignment =
                visionConfigService.getMockAssignment("7ff4f6e53261782ba341ff25");

        assertThat(assignment.get("requiresInventory")).isEqualTo(true);
        List<?> resources = (List<?>) assignment.get("assignedResources");
        assertThat(resources).hasSize(1);
        assertThat(((Map<?, ?>) resources.get(0)).get("serialNumber")).isEqualTo("41444");
    }

    @Test
    void getMockAssignment_fallsBackToTaskDefinitionWhenRuntimeIdDiffers() {
        Map<String, Object> assignment =
                visionConfigService.getMockAssignment("runtime-task-id-not-in-fixture", "feasibility-step-3");

        assertThat(assignment.get("requiresInventory")).isEqualTo(true);
        assertThat(assignment.get("taskInstanceId")).isEqualTo("runtime-task-id-not-in-fixture");
        List<?> resources = (List<?>) assignment.get("assignedResources");
        assertThat(((Map<?, ?>) resources.get(0)).get("serialNumber")).isEqualTo("41444");
    }

    @Test
    void getMockAssignment_siteSurveyHasNoInventory() {
        Map<String, Object> assignment =
                visionConfigService.getMockAssignment("5dfff63611e7a5390b75a50f");

        assertThat(assignment.get("requiresInventory")).isEqualTo(false);
        assertThat((List<?>) assignment.get("assignedResources")).isEmpty();
    }

    @Test
    void getAnalysisStub_resolvesPhotoType() {
        Map<String, Object> stub = visionConfigService.getAnalysisStub("ONT_SERIAL_LABEL");

        assertThat(stub.get("serialNumber")).isEqualTo("41444");
    }

    @Test
    void getAnalysisStub_failScenarioWithoutTypedStubReturnsGenericFail() {
        Map<String, Object> stub = visionConfigService.getAnalysisStub("FIBER_CABINET", true);

        assertThat(stub.get("sampleImageMatched")).isEqualTo(false);
        assertThat(stub.get("confidence")).isEqualTo(0.2);
    }

    @Test
    void findEvidenceGroup_returnsSampleImageFromValidationRules() {
        assertThat(visionConfigService.findEvidenceGroup("TASK-1003", 1))
                .hasValueSatisfying(photo -> {
                    assertThat(photo.photoType()).isEqualTo("FIBER_CABINET");
                    assertThat(photo.sampleImage()).isEqualTo("Circle Manhole - Airtel.jpeg");
                });
    }

    @Test
    void matchesEvidenceSampleImage_acceptsOriginalAndSanitizedNames() {
        String expected = "Circle Manhole - Airtel.jpeg";
        assertThat(VisionConfigService.matchesSampleImage(
                        expected, "C:/photos/" + expected))
                .isTrue();
        assertThat(VisionConfigService.matchesSampleImage(
                        expected,
                        "a1b2c3d4-e5f6-7890-abcd-ef1234567890_Circle_Manhole_-_Airtel.jpeg"))
                .isTrue();
        assertThat(VisionConfigService.matchesSampleImage(
                        expected, "fiber_cabinet_slot1.jpg"))
                .isFalse();
        assertThat(VisionConfigService.matchesSampleImage(
                        "CPS-or-CX-Battery-details.jpeg",
                        "a1b2c3d4-e5f6-7890-abcd-ef1234567890_CPS-or-CX-Battery-details.jpeg"))
                .isTrue();
    }

    @Test
    void matchesEvidenceSampleImage_unknownSlotDoesNotBlock() {
        assertThat(visionConfigService.matchesEvidenceSampleImage("TASK-1003", 99, "anything.jpg"))
                .isTrue();
    }

    @Test
    void mockFailMessage_usesValidationRuleFailMessage() {
        assertThat(visionConfigService.mockFailMessage("TASK-1001", 1))
                .isEqualTo("Serial does not match UIM device 4-1650008 (expected 41444)");
        assertThat(visionConfigService.mockFailMessage("feasibility-step-3", 1))
                .isEqualTo("Serial does not match UIM device 4-1650008 (expected 41444)");
        assertThat(visionConfigService.mockFailMessage("TASK-1002", 1))
                .isEqualTo("OCR cable type does not match expected ADSS");
        assertThat(visionConfigService.mockFailMessage("TASK-1002", 2))
                .isEqualTo("Manufacturer OCR does not match expected FINOLEX");
    }

    @Test
    void uploadedFileName_prefersOriginalOverStoragePath() {
        assertThat(VisionConfigService.uploadedFileName(
                        "camera_capture.jpg",
                        "a1b2c3d4-e5f6-7890-abcd-ef1234567890_CPS-or-CX-Battery-details.jpeg"))
                .isEqualTo("camera_capture.jpg");
        assertThat(VisionConfigService.uploadedFileName(
                        null, "a1b2c3d4-e5f6-7890-abcd-ef1234567890_CPS-or-CX-Battery-details.jpeg"))
                .isEqualTo("CPS-or-CX-Battery-details.jpeg");
    }

    @Test
    void sampleImageMismatchMessage_includesExpectedAndUploadedNames() {
        var required = visionConfigService.findEvidenceGroup("TASK-1003", 1).orElseThrow();
        String message = visionConfigService.sampleImageMismatchMessage(required, "camera_capture.jpg");

        assertThat(message).contains("camera_capture.jpg");
        assertThat(message).contains("Circle Manhole - Airtel.jpeg");
        assertThat(message).contains("Fiber Cabinet");
    }

    @Test
    void getRequiredPhotos_unknownTaskReturnsEmpty() {
        assertThat(visionConfigService.getRequiredPhotos("missing-task")).isEmpty();
    }

    @Test
    void hasValidationProfile_knownTaskIsTrue() {
        assertThat(visionConfigService.hasValidationProfile("feasibility-step-3")).isTrue();
        assertThat(visionConfigService.hasValidationProfile("missing-task")).isFalse();
    }

    @Test
    void getDecisionPolicy_loadsFromConfig() {
        DecisionPolicyDto policy = visionConfigService.getDecisionPolicy();

        assertThat(policy.resolvedAutoApproveThreshold()).isEqualTo(95);
        assertThat(policy.resolvedSupervisorReviewThreshold()).isEqualTo(80);
        assertThat(policy.resolvedAllowCompletionWithWarnings()).isTrue();
        assertThat(policy.resolvedTaskPassCondition()).isEqualTo("ALL_BLOCKING_RULES_PASS");
    }

    @Test
    void getTaskValidationProfile_includesDecisionPolicy() {
        Map<String, Object> profile = visionConfigService.getTaskValidationProfile("TASK-1001");

        assertThat(profile.get("decisionPolicy")).isInstanceOf(Map.class);
    }

    @Test
    void getTaskValidationProfile_unknownTaskThrows() {
        assertThatThrownBy(() -> visionConfigService.getTaskValidationProfile("missing-task"))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
