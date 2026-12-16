package com.wfm.integrated.vision.service;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.vision.config.VisionProperties;
import com.wfm.integrated.vision.domain.TaskPhoto;
import com.wfm.integrated.vision.quality.ImageQualityService;
import com.wfm.integrated.vision.repository.TaskPhotoRepository;
import com.wfm.integrated.vision.support.VisionTaskSupport;
import com.wfm.integrated.vision.web.dto.ImageQualityReportDto;
import com.wfm.integrated.vision.web.dto.RequiredPhotoDto;
import com.wfm.integrated.vision.web.dto.TaskPhotoListResponse;
import com.wfm.integrated.vision.web.dto.TaskPhotoResponse;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class PhotoService {

    private static final Logger log = LoggerFactory.getLogger(PhotoService.class);

    /** Set on photos that failed the quality gate so they do not count toward a slot until replaced. */
    public static final String STATUS_QUALITY_FAILED = "quality_failed";

    public static final String STATUS_UPLOADED = "uploaded";

    public static final String STATUS_VALIDATED_PASS = "validated_pass";

    /** Batch size for the age-based retention purge. */
    private static final int RETENTION_BATCH_SIZE = 200;

    private final VisionTaskSupport visionTaskSupport;
    private final VisionConfigService visionConfigService;
    private final TaskPhotoRepository taskPhotoRepository;
    private final ImageQualityService imageQualityService;
    private final Path storageRoot;

    public PhotoService(
            VisionTaskSupport visionTaskSupport,
            VisionConfigService visionConfigService,
            TaskPhotoRepository taskPhotoRepository,
            ImageQualityService imageQualityService,
            VisionProperties visionProperties) {
        this.visionTaskSupport = visionTaskSupport;
        this.visionConfigService = visionConfigService;
        this.taskPhotoRepository = taskPhotoRepository;
        this.imageQualityService = imageQualityService;
        this.storageRoot = initStorageRoot(visionProperties);
    }

    @Transactional
    public TaskPhotoResponse uploadPhoto(
            String taskInstanceId,
            String tenantId,
            MultipartFile file,
            int photoSlot,
            String photoType,
            Double gpsLat,
            Double gpsLng,
            Instant capturedAt,
            String uploadedBy)
            throws IOException {
        return uploadPhoto(
                taskInstanceId,
                tenantId,
                file,
                photoSlot,
                photoType,
                gpsLat,
                gpsLng,
                capturedAt,
                null,
                null,
                uploadedBy,
                false);
    }

    @Transactional
    public TaskPhotoResponse uploadPhoto(
            String taskInstanceId,
            String tenantId,
            MultipartFile file,
            int photoSlot,
            String photoType,
            Double gpsLat,
            Double gpsLng,
            Instant capturedAt,
            String uploadedBy,
            boolean demoPass)
            throws IOException {
        return uploadPhoto(
                taskInstanceId,
                tenantId,
                file,
                photoSlot,
                photoType,
                gpsLat,
                gpsLng,
                capturedAt,
                null,
                null,
                uploadedBy,
                demoPass);
    }

    @Transactional
    public TaskPhotoResponse uploadPhoto(
            String taskInstanceId,
            String tenantId,
            MultipartFile file,
            int photoSlot,
            String photoType,
            Double gpsLat,
            Double gpsLng,
            Instant capturedAt,
            String orientation,
            String cameraModel,
            String uploadedBy,
            boolean demoPass)
            throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File is empty");
        }

        TaskInstanceDocument task = visionTaskSupport.requireTask(taskInstanceId, tenantId);
        visionTaskSupport.requireProcessId(task);
        visionTaskSupport.ensureVisionEnabled(task.getTaskDefinitionId());

        validatePhotoSlot(task.getTaskDefinitionId(), taskInstanceId, photoSlot, photoType);

        byte[] bytes = file.getBytes();
        String contentHash = sha256Hex(bytes);
        // Only the multipart part filename is trusted for sample-image matching.
        // Clients copy the real name into Content-Disposition (see mobile copyUriWithFileName).
        String uploadedName = resolveOriginalFileName(file);
        String safeName = sanitizeFilename(uploadedName);
        Instant now = Instant.now();
        Instant captureTime = capturedAt != null ? capturedAt : now;

        // Demo rehearsals can force the quality gate so bundled samples always reach photo validation.
        boolean forceQualityPass = demoPass && visionConfigService.isDemoMode();
        ImageQualityReportDto quality =
                forceQualityPass ? imageQualityService.forcedPass() : imageQualityService.inspect(bytes, safeName);
        boolean qualityBlocks = !forceQualityPass && quality.failed() && imageQualityService.blocksOnFailure();

        Integer width = quality.width();
        Integer height = quality.height();
        // Forced-pass reports omit dimensions — measure from the bytes when needed.
        if (width == null || height == null) {
            int[] dims = readImageDimensions(bytes);
            if (dims != null) {
                width = dims[0];
                height = dims[1];
            }
        }

        String photoId = UUID.randomUUID().toString();
        // On-disk leaf is {uuid}_{actualUploadedName}. Matching uses originalFileName.
        Path stored = storageRoot.resolve(photoId + "_" + safeName);
        Files.write(stored, bytes);

        TaskPhoto photo = new TaskPhoto();
        photo.setId(photoId);
        photo.setTenantId(tenantId);
        photo.setTaskInstanceId(taskInstanceId);
        photo.setOrderId(task.getOrderId());
        photo.setCaptureStep(photoSlot);
        photo.setPhotoType(photoType);
        photo.setFilePath(stored.toString());
        photo.setOriginalFileName(uploadedName);
        photo.setContentHash(contentHash);
        photo.setUploadedBy(uploadedBy);
        photo.setUploadedAt(now);
        photo.setCapturedAt(captureTime);
        // Per-photo GPS from the device at capture time — not the task's job-site location.
        photo.setGpsLat(gpsLat);
        photo.setGpsLng(gpsLng);
        photo.setFileSize(file.getSize() > 0 ? file.getSize() : (long) bytes.length);
        photo.setWidth(width);
        photo.setHeight(height);
        String resolvedOrientation =
                orientation != null && !orientation.isBlank() ? orientation.trim() : orientationOf(width, height);
        photo.setOrientation(resolvedOrientation);
        if (cameraModel != null && !cameraModel.isBlank()) {
            photo.setCameraModel(cameraModel.trim());
        }
        // Demo uploads clear both gates: quality is forced above, AI is marked validated_pass so a
        // follow-up validate call cannot rewrite the slot to validated_fail (e.g. serial mismatch).
        photo.setStatus(qualityBlocks ? STATUS_QUALITY_FAILED : (forceQualityPass ? STATUS_VALIDATED_PASS : STATUS_UPLOADED));
        photo.setQualityStatus(quality.status());
        photo.setQualityReport(imageQualityService.serialize(quality));
        photo.setQualityCheckedAt(quality.checkedAt());
        photo.setCreatedAt(now);
        photo.setUpdatedAt(now);

        return toResponse(taskPhotoRepository.save(photo));
    }

    /** True when this photo was uploaded/approved through the demo force-pass path. */
    public boolean isDemoForcedPass(TaskPhoto photo) {
        ImageQualityReportDto quality = qualityReportOf(photo);
        if (quality == null || quality.metrics() == null) {
            return false;
        }
        Object flag = quality.metrics().get("demoForcedPass");
        return Boolean.TRUE.equals(flag) || "true".equalsIgnoreCase(String.valueOf(flag));
    }

    /**
     * Demo-only shortcut: mark every required photo slot as quality-pass + AI validated_pass so a
     * supervisor can rehearse task completion from the web task modal without capturing photos.
     */
    @Transactional
    public TaskPhotoListResponse demoApproveTask(String taskInstanceId, String tenantId, String uploadedBy)
            throws IOException {
        if (!visionConfigService.isDemoMode()) {
            throw new BusinessRuleViolationException("Demo approve is only available when vision demo mode is on");
        }

        TaskInstanceDocument task = visionTaskSupport.requireTask(taskInstanceId, tenantId);
        visionTaskSupport.requireProcessId(task);
        visionTaskSupport.ensureVisionEnabled(task.getTaskDefinitionId());

        List<RequiredPhotoDto> required = visionConfigService.getRequiredPhotos(task.getTaskDefinitionId());
        List<TaskPhoto> existing = new ArrayList<>(
                taskPhotoRepository.findByTaskInstanceIdOrderByCaptureStepAscUploadedAtAsc(taskInstanceId));

        for (RequiredPhotoDto slot : required) {
            Optional<TaskPhoto> preferred = existing.stream()
                    .filter(photo -> photo.getCaptureStep() == slot.photoSlot())
                    .max(Comparator.comparing(
                            photo -> photo.getUploadedAt() != null ? photo.getUploadedAt() : Instant.EPOCH));
            if (preferred.isPresent()) {
                applyDemoSuccess(preferred.get());
            } else {
                TaskPhoto created = createDemoPlaceholderPhoto(task, tenantId, slot, uploadedBy);
                existing.add(created);
            }
        }

        return listPhotos(taskInstanceId, tenantId);
    }

    private void applyDemoSuccess(TaskPhoto photo) {
        ImageQualityReportDto quality = imageQualityService.forcedPass();
        photo.setQualityStatus(quality.status());
        photo.setQualityReport(imageQualityService.serialize(quality));
        photo.setQualityCheckedAt(quality.checkedAt());
        photo.setStatus(STATUS_VALIDATED_PASS);
        updatePhotoStatus(photo);
    }

    private TaskPhoto createDemoPlaceholderPhoto(
            TaskInstanceDocument task, String tenantId, RequiredPhotoDto slot, String uploadedBy) throws IOException {
        String photoId = UUID.randomUUID().toString();
        byte[] bytes = uniqueDemoPng(slot.photoSlot(), slot.photoType(), photoId);
        String safeName = "demo-pass-" + sanitizeFilename(slot.photoType()) + ".png";
        Path stored = storageRoot.resolve(photoId + "_" + safeName);
        Files.write(stored, bytes);

        Instant now = Instant.now();
        ImageQualityReportDto quality = imageQualityService.forcedPass();
        TaskPhoto photo = new TaskPhoto();
        photo.setId(photoId);
        photo.setTenantId(tenantId);
        photo.setTaskInstanceId(task.getId());
        photo.setOrderId(task.getOrderId());
        photo.setCaptureStep(slot.photoSlot());
        photo.setPhotoType(slot.photoType());
        photo.setFilePath(stored.toString());
        photo.setOriginalFileName(safeName);
        photo.setContentHash(sha256Hex(bytes));
        photo.setUploadedBy(uploadedBy != null ? uploadedBy : "demo");
        photo.setUploadedAt(now);
        photo.setCapturedAt(now);
        photo.setFileSize((long) bytes.length);
        photo.setWidth(16);
        photo.setHeight(16);
        photo.setOrientation("portrait");
        photo.setStatus(STATUS_VALIDATED_PASS);
        photo.setQualityStatus(quality.status());
        photo.setQualityReport(imageQualityService.serialize(quality));
        photo.setQualityCheckedAt(quality.checkedAt());
        photo.setCreatedAt(now);
        photo.setUpdatedAt(now);
        return taskPhotoRepository.save(photo);
    }

    /** Tiny unique PNG per slot so the UNIQUE_HASH fraud rule does not trip during demo approve. */
    private static byte[] uniqueDemoPng(int photoSlot, String photoType, String photoId) throws IOException {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        int seed = (photoSlot * 31) ^ (photoType != null ? photoType.hashCode() : 0) ^ photoId.hashCode();
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int rgb = 0x101010 + ((seed + x * 17 + y * 41) & 0xEFEFEF);
                image.setRGB(x, y, rgb);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", out)) {
            throw new IOException("Could not encode demo placeholder PNG");
        }
        return out.toByteArray();
    }

    /** Re-runs the quality gate on a stored photo, e.g. after thresholds were retuned. */
    @Transactional
    public ImageQualityReportDto recheckQuality(String photoId, String tenantId) throws IOException {
        TaskPhoto photo = requirePhoto(photoId, tenantId);
        Path path = Path.of(photo.getFilePath());
        if (!Files.exists(path)) {
            throw new com.wfm.integrated.common.exception.ResourceNotFoundException(
                    "Photo file not found: " + photoId);
        }

        ImageQualityReportDto quality = imageQualityService.inspect(Files.readAllBytes(path), path.getFileName().toString());
        boolean qualityBlocks = quality.failed() && imageQualityService.blocksOnFailure();
        photo.setQualityStatus(quality.status());
        photo.setQualityReport(imageQualityService.serialize(quality));
        photo.setQualityCheckedAt(quality.checkedAt());
        if (qualityBlocks) {
            photo.setStatus(STATUS_QUALITY_FAILED);
        } else if (STATUS_QUALITY_FAILED.equals(photo.getStatus())) {
            photo.setStatus(STATUS_UPLOADED);
        }
        updatePhotoStatus(photo);
        return quality;
    }

    /** Reads back the report persisted at upload time; null when the photo predates the quality gate. */
    public ImageQualityReportDto qualityReportOf(TaskPhoto photo) {
        return imageQualityService.deserialize(photo.getQualityReport());
    }

    public TaskPhotoListResponse listPhotos(String taskInstanceId, String tenantId) {
        TaskInstanceDocument task = visionTaskSupport.requireTask(taskInstanceId, tenantId);
        visionTaskSupport.requireProcessId(task);
        visionTaskSupport.ensureVisionEnabled(task.getTaskDefinitionId());

        List<TaskPhotoResponse> photos = findPhotosForTask(taskInstanceId).stream()
                .map(this::toResponse)
                .toList();
        return new TaskPhotoListResponse(taskInstanceId, photos, photos.size());
    }

    public List<TaskPhoto> findPhotosForTask(String taskInstanceId) {
        return taskPhotoRepository.findByTaskInstanceIdOrderByCaptureStepAscUploadedAtAsc(taskInstanceId);
    }

    public TaskPhoto requirePhoto(String photoId, String tenantId) {
        TaskPhoto photo = taskPhotoRepository
                .findById(photoId)
                .orElseThrow(() -> new com.wfm.integrated.common.exception.ResourceNotFoundException(
                        "Photo not found: " + photoId));
        if (!tenantId.equals(photo.getTenantId())) {
            throw new com.wfm.integrated.common.exception.ResourceNotFoundException("Photo not found: " + photoId);
        }
        return photo;
    }

    public void updatePhotoStatus(TaskPhoto photo) {
        photo.setUpdatedAt(Instant.now());
        taskPhotoRepository.save(photo);
    }

    /** Removes one photo so the technician can re-upload after a quality failure. */
    @Transactional
    public void deletePhoto(String photoId, String tenantId) {
        TaskPhoto photo = requirePhoto(photoId, tenantId);
        deleteStoredFile(photo.getFilePath());
        taskPhotoRepository.delete(photo);
    }

    @Transactional
    public int deleteAllPhotosForTask(String taskInstanceId, String tenantId) {
        TaskInstanceDocument task = visionTaskSupport.requireTask(taskInstanceId, tenantId);
        visionTaskSupport.requireProcessId(task);
        visionTaskSupport.ensureVisionEnabled(task.getTaskDefinitionId());

        List<TaskPhoto> photos =
                taskPhotoRepository.findByTaskInstanceIdOrderByCaptureStepAscUploadedAtAsc(taskInstanceId);
        for (TaskPhoto photo : photos) {
            deleteStoredFile(photo.getFilePath());
        }
        if (!photos.isEmpty()) {
            taskPhotoRepository.deleteByTaskInstanceId(taskInstanceId);
        }
        return photos.size();
    }

    /**
     * Deletes task photos whose {@code created_at} is strictly before {@code cutoff}, including
     * dependent {@code photo_analyses} / {@code evidence} rows and the stored files.
     *
     * @return number of {@code task_photos} rows removed
     */
    @Transactional
    public int deletePhotosCreatedBefore(Instant cutoff) {
        if (cutoff == null) {
            throw new IllegalArgumentException("cutoff is required");
        }

        int deleted = 0;
        List<TaskPhoto> batch;
        do {
            batch = taskPhotoRepository.findByCreatedAtBefore(cutoff, PageRequest.of(0, RETENTION_BATCH_SIZE));
            if (batch.isEmpty()) {
                break;
            }

            List<String> photoIds = batch.stream().map(TaskPhoto::getId).toList();
            taskPhotoRepository.deletePhotoAnalysesByPhotoIds(photoIds);
            taskPhotoRepository.deleteEvidenceByPhotoIds(photoIds);

            for (TaskPhoto photo : batch) {
                deleteStoredFile(photo.getFilePath());
            }
            taskPhotoRepository.deleteAllInBatch(batch);
            deleted += batch.size();
        } while (batch.size() == RETENTION_BATCH_SIZE);

        if (deleted > 0) {
            log.info("Deleted {} task_photos created before {}", deleted, cutoff);
        }
        return deleted;
    }

    private void validatePhotoSlot(String taskDefinitionId, String taskInstanceId, int photoSlot, String photoType) {
        List<RequiredPhotoDto> required = visionConfigService.getRequiredPhotos(taskDefinitionId);
        Optional<RequiredPhotoDto> match = required.stream()
                .filter(photo -> photo.photoSlot() == photoSlot)
                .findFirst();
        if (match.isEmpty()) {
            throw new BusinessRuleViolationException("photoSlot " + photoSlot + " is not required for this task");
        }
        RequiredPhotoDto rule = match.get();
        if (!rule.photoType().equals(photoType)) {
            throw new BusinessRuleViolationException(
                    "photoType " + photoType + " does not match required type " + rule.photoType()
                            + " for slot " + photoSlot);
        }
        // Rejected frames do not consume the slot budget, otherwise a run of blurry shots would lock
        // the technician out of the slot entirely.
        long existing = taskPhotoRepository.countByTaskInstanceIdAndCaptureStepAndStatusNot(
                taskInstanceId, photoSlot, STATUS_QUALITY_FAILED);
        if (existing >= rule.resolvedMaxPhotos()) {
            throw new BusinessRuleViolationException(
                    "Maximum " + rule.resolvedMaxPhotos() + " photo(s) allowed for " + rule.label());
        }
    }

    private TaskPhotoResponse toResponse(TaskPhoto photo) {
        Instant capturedAt = photo.getCapturedAt() != null ? photo.getCapturedAt() : photo.getUploadedAt();
        Integer width = photo.getWidth();
        Integer height = photo.getHeight();
        ImageQualityReportDto quality = qualityReportOf(photo);
        if (width == null && quality != null) {
            width = quality.width();
        }
        if (height == null && quality != null) {
            height = quality.height();
        }
        String orientation = photo.getOrientation();
        if (orientation == null || orientation.isBlank()) {
            orientation = orientationOf(width, height);
        }
        return new TaskPhotoResponse(
                photo.getId(),
                photo.getTaskInstanceId(),
                photo.getCaptureStep(),
                photo.getPhotoType(),
                photo.getStatus(),
                photo.getOriginalFileName(),
                photo.getContentHash(),
                photo.getGpsLat(),
                photo.getGpsLng(),
                photo.getUploadedAt(),
                capturedAt,
                orientation,
                photo.getCameraModel(),
                photo.getFileSize(),
                width,
                height,
                "/api/v1/vision/photos/" + photo.getId() + "/content",
                quality);
    }

    private static String orientationOf(Integer width, Integer height) {
        if (width == null || height == null || width <= 0 || height <= 0) {
            return null;
        }
        return height >= width ? "portrait" : "landscape";
    }

    private static int[] readImageDimensions(byte[] bytes) {
        try {
            BufferedImage image = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
            if (image == null) {
                return null;
            }
            return new int[] {image.getWidth(), image.getHeight()};
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Path initStorageRoot(VisionProperties visionProperties) {
        try {
            Path root;
            if (visionProperties.hasPhotoStorageDir()) {
                root = Path.of(visionProperties.photoStorageDir());
            } else {
                // Demo-only: VisionProperties already fails startup when this is unset outside demo.
                // Use a CWD-relative folder (gitignored), never java.io.tmpdir.
                root = Path.of("wfm-vision-photos");
                log.warn(
                        "wfm.vision.photo-storage-dir is unset; demo mode storing photos under {}. "
                                + "Set WFM_VISION_PHOTO_DIR for durable storage shared across instances.",
                        root.toAbsolutePath());
            }
            Files.createDirectories(root);
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot create vision photo storage directory", e);
        }
    }

    private static void deleteStoredFile(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(Path.of(filePath));
        } catch (IOException ignored) {
            // best effort when replacing slot
        }
    }

    private static String resolveOriginalFileName(MultipartFile file) {
        String fromMultipart = leafFileName(file != null ? file.getOriginalFilename() : null);
        if (!fromMultipart.isBlank()) {
            return fromMultipart;
        }
        return "upload.jpg";
    }

    private static String leafFileName(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String trimmed = value.trim().replace('\\', '/');
        int slash = trimmed.lastIndexOf('/');
        return slash >= 0 ? trimmed.substring(slash + 1) : trimmed;
    }

    private static String sanitizeFilename(String original) {
        String name = original != null && !original.isBlank() ? original : "upload.jpg";
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
