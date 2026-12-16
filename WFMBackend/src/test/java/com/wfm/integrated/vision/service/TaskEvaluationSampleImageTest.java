package com.wfm.integrated.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.vision.config.VisionProperties;
import com.wfm.integrated.vision.domain.TaskPhoto;
import com.wfm.integrated.vision.engine.EvidenceContext;
import com.wfm.integrated.vision.engine.EvidenceContextBuilder;
import com.wfm.integrated.vision.engine.RuleEngineRegistry;
import com.wfm.integrated.vision.provider.DemoVisionProvider;
import com.wfm.integrated.vision.support.VisionTaskSupport;
import com.wfm.integrated.vision.web.dto.EvaluatedRuleDto;
import com.wfm.integrated.vision.web.dto.ImageQualityReportDto;
import com.wfm.integrated.vision.web.dto.PhotoValidationResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskEvaluationSampleImageTest {

    private static final double SITE_LAT = 17.435;
    private static final double SITE_LNG = 78.456;

    @Mock
    private VisionTaskSupport visionTaskSupport;

    @Mock
    private EvidenceContextBuilder evidenceContextBuilder;

    @Mock
    private RuleEngineRegistry ruleEngineRegistry;

    @Mock
    private PhotoService photoService;

    private VisionConfigService visionConfigService;
    private DemoVisionProvider visionProvider;
    private TaskEvaluationService taskEvaluationService;

    @BeforeEach
    void setUp() throws Exception {
        visionConfigService =
                new VisionConfigService(new ObjectMapper(), new VisionProperties(true, "classpath:vision/", null));
        visionConfigService.loadConfigs();
        visionProvider = new DemoVisionProvider(visionConfigService);
        taskEvaluationService = new TaskEvaluationService(
                visionTaskSupport,
                visionConfigService,
                evidenceContextBuilder,
                ruleEngineRegistry,
                photoService,
                visionProvider);
    }

    @Test
    void validatePhoto_failsWithConfiguredFailMessageWhenUploadedNameDoesNotMatchSampleImage() throws Exception {
        TaskPhoto photo = photo("uuid-photo_camera_capture.jpg", "ONT_SERIAL_LABEL");
        TaskInstanceDocument task = task("feasibility-step-3");
        stubValidateDeps(photo, task, qualityPass(), evidenceAtSite());

        PhotoValidationResponse result = taskEvaluationService.validatePhoto("photo-1", "default");

        assertThat(result.pass()).isFalse();
        assertThat(result.message())
                .isEqualTo("Serial does not match UIM device 4-1650008 (expected 41444)");
        assertThat(result.message()).doesNotContain("does not match the expected sample image");
        assertThat(result.facts()).containsEntry("sampleImageMatched", false);
        assertThat(result.evaluatedRules()).hasSize(3);
        assertThat(rule(result, TaskEvaluationService.QUALITY_RULE_ID).pass()).isTrue();
        assertThat(rule(result, TaskEvaluationService.AI_RULE_ID).pass()).isFalse();
        assertThat(rule(result, TaskEvaluationService.AI_RULE_ID).name()).isEqualTo("Photo validation");
        assertThat(rule(result, TaskEvaluationService.AI_RULE_ID).message())
                .isEqualTo("Serial does not match UIM device 4-1650008 (expected 41444)");
        assertThat(rule(result, TaskEvaluationService.GPS_RULE_ID).pass()).isFalse();
        assertThat(rule(result, TaskEvaluationService.GPS_RULE_ID).message())
                .isEqualTo(TaskEvaluationService.GPS_FAIL_MESSAGE);
        assertThat(photo.getStatus()).isEqualTo("validated_fail");
        verify(photoService).updatePhotoStatus(photo);
        verify(evidenceContextBuilder).build(task);
    }

    @Test
    void validatePhoto_matchingFilenameStillRunsQualityAndGpsWhenQualityFailed() throws Exception {
        TaskPhoto photo = photo(
                "a1b2c3d4-e5f6-7890-abcd-ef1234567890_CPS-or-CX-Battery-details.jpeg", "ONT_SERIAL_LABEL");
        photo.setStatus(PhotoService.STATUS_QUALITY_FAILED);
        photo.setGpsLat(SITE_LAT);
        photo.setGpsLng(SITE_LNG);
        TaskInstanceDocument task = task("TASK-1001");
        stubValidateDeps(photo, task, qualityFail(), evidenceAtSite());

        PhotoValidationResponse result = taskEvaluationService.validatePhoto("photo-1", "default");

        assertThat(result.pass()).isFalse();
        assertThat(result.message()).contains("Quality check failed");
        assertThat(result.evaluatedRules()).hasSize(3);
        assertThat(rule(result, TaskEvaluationService.QUALITY_RULE_ID).pass()).isFalse();
        assertThat(rule(result, TaskEvaluationService.AI_RULE_ID).pass()).isTrue();
        assertThat(rule(result, TaskEvaluationService.GPS_RULE_ID).pass()).isTrue();
        assertThat(rule(result, TaskEvaluationService.GPS_RULE_ID).message())
                .isEqualTo(TaskEvaluationService.GPS_PASS_MESSAGE);
        assertThat(photo.getStatus()).isEqualTo(PhotoService.STATUS_QUALITY_FAILED);
        verify(photoService, never()).updatePhotoStatus(photo);
        verify(evidenceContextBuilder).build(task);
    }

    @Test
    void validatePhoto_runsAllThreeChecksIndependently() throws Exception {
        TaskPhoto photo = photo("uuid-photo_wrong-name.jpg", "ONT_SERIAL_LABEL");
        photo.setGpsLat(SITE_LAT + 0.02);
        photo.setGpsLng(SITE_LNG);
        TaskInstanceDocument task = task("feasibility-step-3");
        stubValidateDeps(photo, task, qualityFail(), evidenceAtSite());

        PhotoValidationResponse result = taskEvaluationService.validatePhoto("photo-1", "default");

        assertThat(result.pass()).isFalse();
        assertThat(result.evaluatedRules()).extracting(EvaluatedRuleDto::pass).containsExactly(false, false, false);
        assertThat(rule(result, TaskEvaluationService.QUALITY_RULE_ID).decisionMessage())
                .isEqualTo(TaskEvaluationService.QUALITY_FAIL_MESSAGE);
        assertThat(rule(result, TaskEvaluationService.AI_RULE_ID).decisionMessage())
                .isEqualTo("Serial does not match UIM device 4-1650008 (expected 41444)");
        assertThat(rule(result, TaskEvaluationService.GPS_RULE_ID).decisionMessage())
                .isEqualTo(TaskEvaluationService.GPS_FAIL_MESSAGE);
    }

    @Test
    void validatePhoto_usesOriginalFileNameNotStoragePathForFilenameMatch() throws Exception {
        TaskPhoto photo = photo(
                "a1b2c3d4-e5f6-7890-abcd-ef1234567890_CPS-or-CX-Battery-details.jpeg", "ONT_SERIAL_LABEL");
        photo.setOriginalFileName("camera_capture.jpg");
        photo.setGpsLat(SITE_LAT);
        photo.setGpsLng(SITE_LNG);
        TaskInstanceDocument task = task("TASK-1001");
        stubValidateDeps(photo, task, qualityPass(), evidenceAtSite());

        PhotoValidationResponse result = taskEvaluationService.validatePhoto("photo-1", "default");

        assertThat(result.pass()).isFalse();
        assertThat(result.facts()).containsEntry("sampleImageMatched", false);
        assertThat(result.facts()).containsEntry("uploadedFileName", "camera_capture.jpg");
        assertThat(rule(result, TaskEvaluationService.AI_RULE_ID).pass()).isFalse();
        assertThat(rule(result, TaskEvaluationService.AI_RULE_ID).message())
                .isEqualTo("Serial does not match UIM device 4-1650008 (expected 41444)");
    }

    @Test
    void validatePhoto_filenameGateUsesEvidenceSampleImageRuleIdNotInventorySerial() throws Exception {
        TaskPhoto photo = photo(
                "a1b2c3d4-e5f6-7890-abcd-ef1234567890_CPS-or-CX-Battery-details.jpeg", "ONT_SERIAL_LABEL");
        photo.setOriginalFileName("CPS-or-CX-Battery-details.jpeg");
        photo.setGpsLat(SITE_LAT);
        photo.setGpsLng(SITE_LNG);
        TaskInstanceDocument task = task("TASK-1001");
        stubValidateDeps(photo, task, qualityPass(), evidenceAtSite());

        PhotoValidationResponse result = taskEvaluationService.validatePhoto("photo-1", "default");

        assertThat(result.pass()).isTrue();
        assertThat(result.evaluatedRules())
                .extracting(EvaluatedRuleDto::ruleId)
                .containsExactly(
                        TaskEvaluationService.QUALITY_RULE_ID,
                        TaskEvaluationService.AI_RULE_ID,
                        TaskEvaluationService.GPS_RULE_ID);
        assertThat(result.evaluatedRules()).noneMatch(rule -> "T3_INV_SERIAL_MATCH".equals(rule.ruleId()));
    }

    @Test
    void validatePhoto_passesWhenQualityFilenameAndGpsAllSucceed() throws Exception {
        TaskPhoto photo = photo(
                "a1b2c3d4-e5f6-7890-abcd-ef1234567890_CPS-or-CX-Battery-details.jpeg", "ONT_SERIAL_LABEL");
        photo.setOriginalFileName("CPS-or-CX-Battery-details.jpeg");
        photo.setGpsLat(SITE_LAT + 0.0001);
        photo.setGpsLng(SITE_LNG + 0.0001);
        TaskInstanceDocument task = task("TASK-1001");
        stubValidateDeps(photo, task, qualityPass(), evidenceAtSite());

        PhotoValidationResponse result = taskEvaluationService.validatePhoto("photo-1", "default");

        assertThat(result.pass()).isTrue();
        assertThat(result.message()).isEqualTo(TaskEvaluationService.AI_PASS_MESSAGE);
        assertThat(result.evaluatedRules()).extracting(EvaluatedRuleDto::pass).containsExactly(true, true, true);
        assertThat(rule(result, TaskEvaluationService.GPS_RULE_ID).message())
                .isEqualTo(TaskEvaluationService.GPS_PASS_MESSAGE);
        assertThat(photo.getStatus()).isEqualTo(PhotoService.STATUS_VALIDATED_PASS);
        verify(photoService).updatePhotoStatus(photo);
    }

    private void stubValidateDeps(
            TaskPhoto photo, TaskInstanceDocument task, ImageQualityReportDto quality, EvidenceContext evidence)
            throws Exception {
        when(photoService.requirePhoto("photo-1", "default")).thenReturn(photo);
        when(visionTaskSupport.requireTask("task-1", "default")).thenReturn(task);
        when(photoService.qualityReportOf(photo)).thenReturn(quality);
        when(photoService.isDemoForcedPass(photo)).thenReturn(false);
        when(evidenceContextBuilder.build(task)).thenReturn(evidence);
    }

    private static EvaluatedRuleDto rule(PhotoValidationResponse result, String ruleId) {
        return result.evaluatedRules().stream()
                .filter(rule -> ruleId.equals(rule.ruleId()))
                .findFirst()
                .orElseThrow();
    }

    private static ImageQualityReportDto qualityPass() {
        return new ImageQualityReportDto(
                true,
                "pass",
                TaskEvaluationService.QUALITY_PASS_MESSAGE,
                "opencv",
                1920,
                1080,
                2.0,
                List.of(),
                List.of(),
                Map.of(),
                Instant.now());
    }

    private static ImageQualityReportDto qualityFail() {
        return new ImageQualityReportDto(
                false,
                "fail",
                TaskEvaluationService.QUALITY_FAIL_MESSAGE,
                "opencv",
                1920,
                1080,
                2.0,
                List.of(),
                List.of("Blurred image — hold the camera steady"),
                Map.of(),
                Instant.now());
    }

    private static EvidenceContext evidenceAtSite() {
        return new EvidenceContext(
                "task-1",
                "TASK-1001",
                "fiber_feasibility_check",
                null,
                List.of(),
                Map.of(),
                Map.of(),
                Map.of(),
                Set.of(),
                Map.of(),
                Map.of("location", Map.of("latitude", SITE_LAT, "longitude", SITE_LNG)));
    }

    private static TaskPhoto photo(String filePath, String photoType) {
        TaskPhoto photo = new TaskPhoto();
        photo.setId("photo-1");
        photo.setTaskInstanceId("task-1");
        photo.setCaptureStep(1);
        photo.setPhotoType(photoType);
        photo.setFilePath(filePath);
        photo.setStatus(PhotoService.STATUS_UPLOADED);
        return photo;
    }

    private static TaskInstanceDocument task(String taskDefinitionId) {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId("task-1");
        task.setTenantId("default");
        task.setTaskDefinitionId(taskDefinitionId);
        return task;
    }
}
