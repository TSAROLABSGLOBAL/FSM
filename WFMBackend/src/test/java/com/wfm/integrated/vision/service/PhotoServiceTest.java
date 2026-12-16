package com.wfm.integrated.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.vision.config.VisionProperties;
import com.wfm.integrated.vision.domain.TaskPhoto;
import com.wfm.integrated.vision.quality.BufferedImageQualityAnalyzer;
import com.wfm.integrated.vision.quality.ImageQualityEvaluator;
import com.wfm.integrated.vision.quality.ImageQualityProperties;
import com.wfm.integrated.vision.quality.ImageQualityService;
import com.wfm.integrated.vision.quality.OpenCvImageQualityAnalyzer;
import com.wfm.integrated.vision.quality.TestImages;
import com.wfm.integrated.vision.repository.TaskPhotoRepository;
import com.wfm.integrated.vision.support.VisionTaskSupport;
import com.wfm.integrated.vision.web.dto.RequiredPhotoDto;
import com.wfm.integrated.vision.web.dto.TaskPhotoResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class PhotoServiceTest {

    private static final String ONT_TASK_ID = "7ff4f6e53261782ba341ff25";

    @Mock
    private VisionTaskSupport visionTaskSupport;

    @Mock
    private VisionConfigService visionConfigService;

    @Mock
    private TaskPhotoRepository taskPhotoRepository;

    @TempDir
    Path tempDir;

    private PhotoService photoService;

    @BeforeEach
    void setUp() {
        ImageQualityService imageQualityService = new ImageQualityService(
                ImageQualityProperties.defaults(),
                new ImageQualityEvaluator(),
                new OpenCvImageQualityAnalyzer(),
                new BufferedImageQualityAnalyzer(),
                new ObjectMapper().findAndRegisterModules());
        photoService = new PhotoService(
                visionTaskSupport,
                visionConfigService,
                taskPhotoRepository,
                imageQualityService,
                new VisionProperties(true, "classpath:vision/", tempDir.toString()));
    }

    @Test
    void uploadPhoto_persistsPhotoAndPassingQualityReportForValidSlot() throws Exception {
        stubSlot(new RequiredPhotoDto(1, "ONT_SERIAL_LABEL", "Serial", null, null, 1, 5), 0L);
        when(taskPhotoRepository.save(any(TaskPhoto.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MockMultipartFile file = new MockMultipartFile(
                "file", "serial.png", "image/png", TestImages.png(TestImages.sharpTiles()));

        TaskPhotoResponse response = photoService.uploadPhoto(
                ONT_TASK_ID, "default", file, 1, "ONT_SERIAL_LABEL", 12.97, 77.59, null, "tech-1");

        assertThat(response.photoSlot()).isEqualTo(1);
        assertThat(response.photoType()).isEqualTo("ONT_SERIAL_LABEL");
        assertThat(response.contentHash()).isNotBlank();
        assertThat(response.downloadUrl()).contains("/api/v1/vision/photos/");
        assertThat(response.status()).isEqualTo(PhotoService.STATUS_UPLOADED);
        assertThat(response.gpsLat()).isEqualTo(12.97);
        assertThat(response.gpsLng()).isEqualTo(77.59);
        assertThat(response.capturedAt()).isNotNull();
        assertThat(response.fileSize()).isPositive();
        assertThat(response.width()).isNotNull();
        assertThat(response.height()).isNotNull();
        assertThat(response.orientation()).isIn("portrait", "landscape");
        assertThat(response.qualityCheck()).isNotNull();
        assertThat(response.qualityCheck().pass()).isTrue();
        assertThat(response.qualityCheck().summary()).isEqualTo("Quality check success");

        ArgumentCaptor<TaskPhoto> captor = ArgumentCaptor.forClass(TaskPhoto.class);
        verify(taskPhotoRepository).save(captor.capture());
        TaskPhoto saved = captor.getValue();
        assertThat(saved.getOriginalFileName()).isEqualTo("serial.png");
        assertThat(saved.getFilePath()).endsWith("_serial.png");
        assertThat(saved.getFilePath()).doesNotContain("CPS-or-CX-Battery-details");
        assertThat(saved.getTaskInstanceId()).isEqualTo(ONT_TASK_ID);
        assertThat(saved.getGpsLat()).isEqualTo(12.97);
        assertThat(saved.getGpsLng()).isEqualTo(77.59);
        assertThat(saved.getCapturedAt()).isNotNull();
        assertThat(saved.getFileSize()).isPositive();
        assertThat(saved.getQualityStatus()).isEqualTo("pass");
        assertThat(saved.getQualityReport()).contains("Quality check success");
        assertThat(saved.getQualityCheckedAt()).isNotNull();
    }

    @Test
    void uploadPhoto_persistsClientOrientationAndCameraModel() throws Exception {
        stubSlot(new RequiredPhotoDto(1, "ONT_SERIAL_LABEL", "Serial", null, null, 1, 5), 0L);
        when(taskPhotoRepository.save(any(TaskPhoto.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MockMultipartFile file = new MockMultipartFile(
                "file", "serial.png", "image/png", TestImages.png(TestImages.sharpTiles()));

        TaskPhotoResponse response = photoService.uploadPhoto(
                ONT_TASK_ID,
                "default",
                file,
                1,
                "ONT_SERIAL_LABEL",
                12.97,
                77.59,
                null,
                "portrait",
                "Pixel 8",
                "tech-1",
                false);

        assertThat(response.orientation()).isEqualTo("portrait");
        assertThat(response.cameraModel()).isEqualTo("Pixel 8");

        ArgumentCaptor<TaskPhoto> captor = ArgumentCaptor.forClass(TaskPhoto.class);
        verify(taskPhotoRepository).save(captor.capture());
        assertThat(captor.getValue().getCameraModel()).isEqualTo("Pixel 8");
        assertThat(captor.getValue().getOrientation()).isEqualTo("portrait");
    }

    @Test
    void uploadPhoto_usesMultipartFilenameForOriginalFileName() throws Exception {
        stubSlot(new RequiredPhotoDto(1, "ONT_SERIAL_LABEL", "Serial", "CPS-or-CX-Battery-details.jpeg", null, 1, 5), 0L);
        when(taskPhotoRepository.save(any(TaskPhoto.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Multipart leaf is the only trusted name (mobile copies the real name into Content-Disposition).
        MockMultipartFile file = new MockMultipartFile(
                "file", "IMG_20260831_120000.jpg", "image/jpeg", TestImages.png(TestImages.sharpTiles()));

        TaskPhotoResponse response = photoService.uploadPhoto(
                ONT_TASK_ID,
                "default",
                file,
                1,
                "ONT_SERIAL_LABEL",
                null,
                null,
                null,
                "portrait",
                "Pixel 8",
                "tech-1",
                false);

        assertThat(response.originalFileName()).isEqualTo("IMG_20260831_120000.jpg");

        ArgumentCaptor<TaskPhoto> captor = ArgumentCaptor.forClass(TaskPhoto.class);
        verify(taskPhotoRepository).save(captor.capture());
        assertThat(captor.getValue().getOriginalFileName()).isEqualTo("IMG_20260831_120000.jpg");
        assertThat(captor.getValue().getFilePath()).contains("IMG_20260831_120000.jpg");
        assertThat(captor.getValue().getFilePath()).doesNotContain("CPS-or-CX-Battery-details");
    }

    @Test
    void uploadPhoto_doesNotTreatCacheLeafAsExpectedSampleImage() throws Exception {
        stubSlot(new RequiredPhotoDto(1, "ONT_SERIAL_LABEL", "Serial", "CPS-or-CX-Battery-details.jpeg", null, 1, 5), 0L);
        when(taskPhotoRepository.save(any(TaskPhoto.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Without copyUriWithFileName, Expo may send 61.jpg — that must never become the sample name.
        MockMultipartFile file = new MockMultipartFile(
                "file", "61.jpg", "image/jpeg", TestImages.png(TestImages.sharpTiles()));

        TaskPhotoResponse response = photoService.uploadPhoto(
                ONT_TASK_ID,
                "default",
                file,
                1,
                "ONT_SERIAL_LABEL",
                null,
                null,
                null,
                "portrait",
                "Pixel 8",
                "tech-1",
                false);

        assertThat(response.originalFileName()).isEqualTo("61.jpg");
        assertThat(response.originalFileName()).isNotEqualTo("CPS-or-CX-Battery-details.jpeg");
    }

    @Test
    void uploadPhoto_flagsQualityFailureAndKeepsTheFileForReview() throws Exception {
        stubSlot(new RequiredPhotoDto(1, "ONT_SERIAL_LABEL", "Serial", null, null, 1, 5), 0L);
        when(taskPhotoRepository.save(any(TaskPhoto.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MockMultipartFile file = new MockMultipartFile(
                "file", "serial.jpg", "image/jpeg", "fake-image".getBytes(StandardCharsets.UTF_8));

        TaskPhotoResponse response = photoService.uploadPhoto(
                ONT_TASK_ID, "default", file, 1, "ONT_SERIAL_LABEL", null, null, null, "tech-1");

        assertThat(response.status()).isEqualTo(PhotoService.STATUS_QUALITY_FAILED);
        assertThat(response.qualityCheck().pass()).isFalse();
        assertThat(response.qualityCheck().summary()).isEqualTo("Quality check failed");
        assertThat(response.qualityCheck().failureReasons()).isNotEmpty();
        verify(taskPhotoRepository).save(any(TaskPhoto.class));
    }

    @Test
    void uploadPhoto_demoPassForcesQualitySuccessEvenForCorruptBytes() throws Exception {
        stubSlot(new RequiredPhotoDto(1, "ONT_SERIAL_LABEL", "Serial", null, null, 1, 5), 0L);
        when(visionConfigService.isDemoMode()).thenReturn(true);
        when(taskPhotoRepository.save(any(TaskPhoto.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MockMultipartFile file = new MockMultipartFile(
                "file", "serial.jpg", "image/jpeg", "fake-image".getBytes(StandardCharsets.UTF_8));

        TaskPhotoResponse response = photoService.uploadPhoto(
                ONT_TASK_ID, "default", file, 1, "ONT_SERIAL_LABEL", null, null, null, "tech-1", true);

        assertThat(response.status()).isEqualTo(PhotoService.STATUS_VALIDATED_PASS);
        assertThat(response.qualityCheck().pass()).isTrue();
        assertThat(response.qualityCheck().summary()).isEqualTo("Quality check success");
        assertThat(response.qualityCheck().metrics()).containsEntry("demoForcedPass", true);
    }

    @Test
    void demoApproveTask_marksEveryRequiredSlotQualityAndAiSuccess() throws Exception {
        TaskInstanceDocument task = ontTask();
        when(visionConfigService.isDemoMode()).thenReturn(true);
        when(visionTaskSupport.requireTask(ONT_TASK_ID, "default")).thenReturn(task);
        when(visionTaskSupport.requireProcessId(task)).thenReturn("fiber_feasibility_check");
        when(visionConfigService.getRequiredPhotos("feasibility-step-3"))
                .thenReturn(List.of(
                        new RequiredPhotoDto(1, "ONT_SERIAL_LABEL", "Serial", null, null, 1, 5),
                        new RequiredPhotoDto(2, "ONT_MOUNTED", "Mounted", null, null, 1, 5)));
        when(taskPhotoRepository.findByTaskInstanceIdOrderByCaptureStepAscUploadedAtAsc(ONT_TASK_ID))
                .thenReturn(new ArrayList<>())
                .thenAnswer(invocation -> new ArrayList<>());
        when(taskPhotoRepository.save(any(TaskPhoto.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = photoService.demoApproveTask(ONT_TASK_ID, "default", "demo-user");

        ArgumentCaptor<TaskPhoto> captor = ArgumentCaptor.forClass(TaskPhoto.class);
        verify(taskPhotoRepository, org.mockito.Mockito.atLeast(2)).save(captor.capture());
        assertThat(captor.getAllValues())
                .filteredOn(photo -> PhotoService.STATUS_VALIDATED_PASS.equals(photo.getStatus()))
                .hasSizeGreaterThanOrEqualTo(2)
                .allSatisfy(photo -> {
                    assertThat(photo.getQualityStatus()).isEqualTo("pass");
                    assertThat(photo.getQualityReport()).contains("Quality check success");
                });
        assertThat(response.taskInstanceId()).isEqualTo(ONT_TASK_ID);
    }

    @Test
    void uploadPhoto_rejectsWhenMaxPhotosReached() {
        stubSlot(new RequiredPhotoDto(1, "ONT_SERIAL_LABEL", "Serial", null, null, 1, 2), 2L);

        MockMultipartFile file =
                new MockMultipartFile("file", "serial.jpg", "image/jpeg", "fake-image".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> photoService.uploadPhoto(
                        ONT_TASK_ID, "default", file, 1, "ONT_SERIAL_LABEL", null, null, null, "tech-1"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Maximum 2");
    }

    private void stubSlot(RequiredPhotoDto slot, long existingPhotos) {
        TaskInstanceDocument task = ontTask();
        when(visionTaskSupport.requireTask(ONT_TASK_ID, "default")).thenReturn(task);
        when(visionTaskSupport.requireProcessId(task)).thenReturn("fiber_feasibility_check");
        when(visionConfigService.getRequiredPhotos("feasibility-step-3")).thenReturn(List.of(slot));
        when(taskPhotoRepository.countByTaskInstanceIdAndCaptureStepAndStatusNot(
                        ONT_TASK_ID, slot.photoSlot(), PhotoService.STATUS_QUALITY_FAILED))
                .thenReturn(existingPhotos);
    }

    @Test
    void uploadPhoto_rejectsInvalidPhotoTypeForSlot() {
        TaskInstanceDocument task = ontTask();
        when(visionTaskSupport.requireTask(ONT_TASK_ID, "default")).thenReturn(task);
        when(visionTaskSupport.requireProcessId(task)).thenReturn("fiber_feasibility_check");
        when(visionConfigService.getRequiredPhotos("feasibility-step-3"))
                .thenReturn(List.of(new RequiredPhotoDto(1, "ONT_SERIAL_LABEL", "Serial", null, null, 1, 5)));

        MockMultipartFile file =
                new MockMultipartFile("file", "serial.jpg", "image/jpeg", "fake-image".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> photoService.uploadPhoto(
                        ONT_TASK_ID, "default", file, 1, "POWER_METER", null, null, null, "tech-1"))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    private static TaskInstanceDocument ontTask() {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId(ONT_TASK_ID);
        task.setTenantId("default");
        task.setTaskDefinitionId("feasibility-step-3");
        task.setProcessDefinitionKey("fiber_feasibility_check");
        task.setOrderId("4cd3008cbdd8cce598194b19");
        task.setStatus("pending");
        return task;
    }
}
