package com.wfm.integrated.vision.web;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.security.TokenPrincipal;
import com.wfm.integrated.vision.domain.TaskPhoto;
import com.wfm.integrated.vision.quality.ImageQualityService;
import com.wfm.integrated.vision.service.PhotoService;
import com.wfm.integrated.vision.service.PhotoValidationService;
import com.wfm.integrated.vision.service.TaskEvaluationService;
import com.wfm.integrated.vision.service.ValidationProfileService;
import com.wfm.integrated.vision.service.VisionHealthService;
import com.wfm.integrated.vision.web.dto.AssignedInventoryDto;
import com.wfm.integrated.vision.web.dto.ImageQualityReportDto;
import com.wfm.integrated.vision.web.dto.PhotoValidationResponse;
import com.wfm.integrated.vision.web.dto.TaskEvaluationResponse;
import com.wfm.integrated.vision.web.dto.TaskPhotoListResponse;
import com.wfm.integrated.vision.web.dto.TaskPhotoResponse;
import com.wfm.integrated.vision.web.dto.ValidationProfileResponse;
import com.wfm.integrated.vision.web.dto.VisionHealthResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/vision")
public class VisionController {

    private static final String DEFAULT_TENANT = "default";

    private final VisionHealthService visionHealthService;
    private final ValidationProfileService validationProfileService;
    private final PhotoService photoService;
    private final PhotoValidationService photoValidationService;
    private final TaskEvaluationService taskEvaluationService;
    private final ImageQualityService imageQualityService;

    public VisionController(
            VisionHealthService visionHealthService,
            ValidationProfileService validationProfileService,
            PhotoService photoService,
            PhotoValidationService photoValidationService,
            TaskEvaluationService taskEvaluationService,
            ImageQualityService imageQualityService) {
        this.visionHealthService = visionHealthService;
        this.validationProfileService = validationProfileService;
        this.photoService = photoService;
        this.photoValidationService = photoValidationService;
        this.taskEvaluationService = taskEvaluationService;
        this.imageQualityService = imageQualityService;
    }

    @GetMapping("/health")
    public VisionHealthResponse health() {
        return visionHealthService.health();
    }

    @GetMapping("/tasks/{taskInstanceId}/validation-profile")
    public ValidationProfileResponse getValidationProfile(
            @PathVariable String taskInstanceId, @AuthenticationPrincipal TokenPrincipal principal) {
        return validationProfileService.getProfile(taskInstanceId, tenant(principal));
    }

    @GetMapping("/tasks/{taskInstanceId}/assigned-inventory")
    public AssignedInventoryDto getAssignedInventory(
            @PathVariable String taskInstanceId, @AuthenticationPrincipal TokenPrincipal principal) {
        return validationProfileService.getAssignedInventory(taskInstanceId, tenant(principal));
    }

    @PostMapping(value = "/tasks/{taskInstanceId}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TaskPhotoResponse uploadPhoto(
            @PathVariable String taskInstanceId,
            @RequestParam("file") MultipartFile file,
            @RequestParam("photoSlot") int photoSlot,
            @RequestParam("photoType") String photoType,
            @RequestParam(required = false) Double gpsLat,
            @RequestParam(required = false) Double gpsLng,
            @RequestParam(required = false) Instant capturedAt,
            @RequestParam(required = false) String orientation,
            @RequestParam(required = false) String cameraModel,
            @RequestParam(required = false, defaultValue = "false") boolean demoPass,
            @AuthenticationPrincipal TokenPrincipal principal)
            throws IOException {
        // Filename for sample-image matching comes only from the multipart part name
        // (Content-Disposition). A separate originalFileName form field is intentionally
        // not accepted — clients could otherwise spoof the expected sampleImage.
        return photoService.uploadPhoto(
                taskInstanceId,
                tenant(principal),
                file,
                photoSlot,
                photoType,
                gpsLat,
                gpsLng,
                capturedAt,
                orientation,
                cameraModel,
                principal != null ? principal.userId() : "unknown",
                demoPass);
    }

    /**
     * Demo-mode only: mark every required slot as quality-check success and validated_pass so the
     * web task modal Demo button can clear the completion gate in one click.
     */
    @PostMapping("/tasks/{taskInstanceId}/demo-approve")
    public TaskPhotoListResponse demoApproveTask(
            @PathVariable String taskInstanceId, @AuthenticationPrincipal TokenPrincipal principal)
            throws IOException {
        return photoService.demoApproveTask(
                taskInstanceId, tenant(principal), principal != null ? principal.userId() : "demo");
    }

    @GetMapping("/tasks/{taskInstanceId}/photos")
    public TaskPhotoListResponse listPhotos(
            @PathVariable String taskInstanceId, @AuthenticationPrincipal TokenPrincipal principal) {
        return photoService.listPhotos(taskInstanceId, tenant(principal));
    }

    @DeleteMapping("/tasks/{taskInstanceId}/photos")
    public Map<String, Object> deleteAllPhotos(
            @PathVariable String taskInstanceId, @AuthenticationPrincipal TokenPrincipal principal) {
        int deleted = photoService.deleteAllPhotosForTask(taskInstanceId, tenant(principal));
        return Map.of("taskInstanceId", taskInstanceId, "deletedCount", deleted);
    }

    /** Discards a single photo, used by the mobile re-upload action after a quality failure. */
    @DeleteMapping("/photos/{photoId}")
    public Map<String, Object> deletePhoto(
            @PathVariable String photoId, @AuthenticationPrincipal TokenPrincipal principal) {
        photoService.deletePhoto(photoId, tenant(principal));
        return Map.of("photoId", photoId, "deleted", true);
    }

    /**
     * Runs the nine OpenCV quality checks on an image without storing it. Lets a client pre-screen a
     * capture before committing it to a validation slot.
     */
    @PostMapping(value = "/quality-check", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImageQualityReportDto checkImageQuality(@RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File is empty");
        }
        return imageQualityService.inspect(file.getBytes(), file.getOriginalFilename());
    }

    /** Re-runs the quality checks against an already uploaded photo and persists the new verdict. */
    @PostMapping("/photos/{photoId}/quality-check")
    public ImageQualityReportDto recheckPhotoQuality(
            @PathVariable String photoId, @AuthenticationPrincipal TokenPrincipal principal) throws IOException {
        return photoService.recheckQuality(photoId, tenant(principal));
    }

    @GetMapping("/photos/{photoId}/content")
    public ResponseEntity<Resource> getPhotoContent(
            @PathVariable String photoId, @AuthenticationPrincipal TokenPrincipal principal) throws IOException {
        TaskPhoto photo = photoService.requirePhoto(photoId, tenant(principal));
        Path path = Path.of(photo.getFilePath());
        if (!Files.exists(path)) {
            throw new ResourceNotFoundException("Photo file not found");
        }
        String contentType = Files.probeContentType(path);
        if (contentType == null || contentType.isBlank()) {
            contentType = "image/jpeg";
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .body(new FileSystemResource(path));
    }

    @PostMapping("/photos/{photoId}/validate")
    public PhotoValidationResponse validatePhoto(
            @PathVariable String photoId, @AuthenticationPrincipal TokenPrincipal principal) throws IOException {
        return photoValidationService.validatePhoto(photoId, tenant(principal));
    }

    @PostMapping("/tasks/{taskInstanceId}/evaluate")
    public TaskEvaluationResponse evaluateTask(
            @PathVariable String taskInstanceId, @AuthenticationPrincipal TokenPrincipal principal)
            throws IOException {
        return taskEvaluationService.evaluateTask(taskInstanceId, tenant(principal));
    }

    private static String tenant(TokenPrincipal principal) {
        return principal != null && principal.tenantId() != null ? principal.tenantId() : DEFAULT_TENANT;
    }
}
