package com.wfm.integrated.vision.engine;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.vision.domain.TaskPhoto;
import com.wfm.integrated.vision.inventory.AssignedInventoryService;
import com.wfm.integrated.vision.provider.VisionProvider;
import com.wfm.integrated.vision.quality.ImageQualityService;
import com.wfm.integrated.vision.repository.TaskPhotoRepository;
import com.wfm.integrated.vision.service.VisionConfigService;
import com.wfm.integrated.vision.service.WorkOrderContextService;
import com.wfm.integrated.vision.web.dto.AssignedInventoryDto;
import com.wfm.integrated.vision.web.dto.ImageQualityReportDto;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class EvidenceContextBuilder {

    private final TaskPhotoRepository taskPhotoRepository;
    private final VisionProvider visionProvider;
    private final AssignedInventoryService assignedInventoryService;
    private final VisionConfigService visionConfigService;
    private final WorkOrderContextService workOrderContextService;
    private final ImageQualityService imageQualityService;

    public EvidenceContextBuilder(
            TaskPhotoRepository taskPhotoRepository,
            VisionProvider visionProvider,
            AssignedInventoryService assignedInventoryService,
            VisionConfigService visionConfigService,
            WorkOrderContextService workOrderContextService,
            ImageQualityService imageQualityService) {
        this.taskPhotoRepository = taskPhotoRepository;
        this.visionProvider = visionProvider;
        this.assignedInventoryService = assignedInventoryService;
        this.visionConfigService = visionConfigService;
        this.workOrderContextService = workOrderContextService;
        this.imageQualityService = imageQualityService;
    }

    public EvidenceContext build(TaskInstanceDocument task) throws IOException {
        String taskInstanceId = task.getId();
        String taskDefinitionId = task.getTaskDefinitionId();
        List<TaskPhoto> storedPhotos =
                taskPhotoRepository.findByTaskInstanceIdOrderByCaptureStepAscUploadedAtAsc(taskInstanceId);

        Map<Integer, Map<String, Object>> evidenceBySlot = new LinkedHashMap<>();
        Map<Integer, Map<String, Object>> metadataByPhotoSlot = new LinkedHashMap<>();
        Map<Integer, Map<String, Object>> ocrByPhotoSlot = new LinkedHashMap<>();
        Map<Integer, Map<String, Object>> visionByPhotoSlot = new LinkedHashMap<>();
        Set<String> contentHashes = new HashSet<>();
        List<EvidenceContext.PhotoEvidence> photoEvidenceList = storedPhotos.stream()
                .map(photo -> toPhotoEvidence(
                        photo,
                        taskDefinitionId,
                        evidenceBySlot,
                        metadataByPhotoSlot,
                        ocrByPhotoSlot,
                        visionByPhotoSlot))
                .toList();

        contentHashes.addAll(photoEvidenceList.stream()
                .map(EvidenceContext.PhotoEvidence::contentHash)
                .filter(hash -> hash != null && !hash.isBlank())
                .toList());

        AssignedInventoryDto inventory = visionConfigService.toAssignedInventoryDto(
                assignedInventoryService.getAssignment(taskInstanceId, taskDefinitionId));
        Map<String, Object> workOrder = workOrderContextService.buildForTask(task);

        return new EvidenceContext(
                taskInstanceId,
                taskDefinitionId,
                task.getProcessDefinitionKey(),
                inventory,
                photoEvidenceList,
                metadataByPhotoSlot,
                ocrByPhotoSlot,
                visionByPhotoSlot,
                contentHashes,
                evidenceBySlot,
                workOrder);
    }

    public RuleEvaluationContext toRuleContext(EvidenceContext evidence, Integer currentPhotoSlot, String currentPhotoId) {
        return new RuleEvaluationContext(
                evidence.taskInstanceId(),
                evidence.taskDefinitionId(),
                evidence.assignedInventory(),
                evidence.workOrder(),
                evidence.photos(),
                evidence.evidenceBySlot(),
                evidence.metadataByPhotoSlot(),
                currentPhotoSlot,
                currentPhotoId);
    }

    private EvidenceContext.PhotoEvidence toPhotoEvidence(
            TaskPhoto photo,
            String taskDefinitionId,
            Map<Integer, Map<String, Object>> evidenceBySlot,
            Map<Integer, Map<String, Object>> metadataByPhotoSlot,
            Map<Integer, Map<String, Object>> ocrByPhotoSlot,
            Map<Integer, Map<String, Object>> visionByPhotoSlot) {
        Map<String, Object> analysis = analyzePhoto(photo, taskDefinitionId);
        Map<String, Object> metadata = buildPhotoMetadata(photo, imageQualityService.deserialize(photo.getQualityReport()));

        int slot = photo.getCaptureStep();
        metadataByPhotoSlot.put(slot, metadata);
        mergeSlotEvidence(evidenceBySlot, slot, analysis);
        ocrByPhotoSlot.put(slot, analysis);
        visionByPhotoSlot.put(slot, analysis);

        return new EvidenceContext.PhotoEvidence(
                photo.getId(),
                slot,
                photo.getPhotoType(),
                photo.getContentHash(),
                metadata,
                analysis);
    }

    private Map<String, Object> analyzePhoto(TaskPhoto photo, String taskDefinitionId) {
        try {
            byte[] bytes = readPhotoBytes(photo.getFilePath());
            String uploadedName = VisionConfigService.uploadedFileName(photo.getOriginalFileName(), photo.getFilePath());
            boolean sampleMismatch = !visionConfigService.matchesEvidenceSampleImage(
                    taskDefinitionId, photo.getCaptureStep(), uploadedName);
            boolean failScenario =
                    VisionConfigService.isFailDemoUpload(photo.getFilePath())
                            || VisionConfigService.isFailDemoUpload(uploadedName)
                            || sampleMismatch;
            Map<String, Object> analysis = new LinkedHashMap<>(visionProvider.analyze(
                    photo.getPhotoType(),
                    bytes,
                    EnumSet.allOf(EngineType.class),
                    failScenario,
                    photo.getFilePath()));
            analysis.put("sampleImageMatched", !sampleMismatch);
            analysis.put("uploadedFileName", uploadedName);
            visionConfigService
                    .findEvidenceGroup(taskDefinitionId, photo.getCaptureStep())
                    .map(group -> group.sampleImage())
                    .filter(name -> name != null && !name.isBlank())
                    .ifPresent(name -> analysis.put("expectedSampleImage", name));
            return analysis;
        } catch (Exception ex) {
            return Map.of("analysisError", ex.getMessage());
        }
    }

    private static byte[] readPhotoBytes(String filePath) throws IOException {
        if (filePath == null || filePath.isBlank()) {
            return new byte[0];
        }
        Path path = Path.of(filePath);
        if (!Files.exists(path)) {
            return new byte[0];
        }
        return Files.readAllBytes(path);
    }

    private static Map<String, Object> buildPhotoMetadata(TaskPhoto photo, ImageQualityReportDto quality) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("photoId", photo.getId());
        metadata.put("photoSlot", photo.getCaptureStep());
        metadata.put("photoType", photo.getPhotoType());
        metadata.put("contentHash", photo.getContentHash());
        metadata.put("uploadedAt", photo.getUploadedAt());
        Instant captureTime = photo.getCapturedAt() != null ? photo.getCapturedAt() : photo.getUploadedAt();
        metadata.put("capturedAt", captureTime);
        metadata.put("captureTime", captureTime);
        if (photo.getFileSize() != null) {
            metadata.put("fileSize", photo.getFileSize());
        }
        Integer width = photo.getWidth() != null ? photo.getWidth() : (quality != null ? quality.width() : null);
        Integer height = photo.getHeight() != null ? photo.getHeight() : (quality != null ? quality.height() : null);
        if (width != null) {
            metadata.put("width", width);
        }
        if (height != null) {
            metadata.put("height", height);
        }
        if (photo.getOrientation() != null && !photo.getOrientation().isBlank()) {
            metadata.put("orientation", photo.getOrientation());
        } else if (width != null && height != null) {
            metadata.put("orientation", height >= width ? "portrait" : "landscape");
        }
        if (photo.getCameraModel() != null && !photo.getCameraModel().isBlank()) {
            metadata.put("cameraModel", photo.getCameraModel());
        }
        // Feeds the OPENCV_QUALITY_PASS operator used by the T*_IMG_QUALITY rules.
        if (quality != null) {
            metadata.put("opencv", ImageQualityService.toRuleEngineFacts(quality));
        }
        // Photo-level GPS (capture point). Task/job-site location stays on workOrder.location.
        if (photo.getGpsLat() != null && photo.getGpsLng() != null) {
            Map<String, Object> gps = new LinkedHashMap<>();
            gps.put("latitude", photo.getGpsLat());
            gps.put("longitude", photo.getGpsLng());
            gps.put("gpsLatitude", photo.getGpsLat());
            gps.put("gpsLongitude", photo.getGpsLng());
            metadata.put("gps", gps);
            metadata.put("latitude", photo.getGpsLat());
            metadata.put("longitude", photo.getGpsLng());
            metadata.put("gpsLatitude", photo.getGpsLat());
            metadata.put("gpsLongitude", photo.getGpsLng());
        }
        return metadata;
    }

    @SuppressWarnings("unchecked")
    private static void mergeSlotEvidence(Map<Integer, Map<String, Object>> evidenceBySlot, int slot, Map<String, Object> analysis) {
        Map<String, Object> merged = new LinkedHashMap<>(evidenceBySlot.getOrDefault(slot, Map.of()));
        double existingConfidence = asConfidence(merged.get("confidence"));
        double incomingConfidence = asConfidence(analysis.get("confidence"));
        for (Map.Entry<String, Object> entry : analysis.entrySet()) {
            String key = entry.getKey();
            if ("confidence".equals(key) || "providerId".equals(key) || "enginesRequested".equals(key) || "imageBytesReceived".equals(key)) {
                continue;
            }
            Object incoming = entry.getValue();
            Object current = merged.get(key);
            if (current == null) {
                merged.put(key, incoming);
            } else if (incomingConfidence >= existingConfidence) {
                merged.put(key, incoming);
            }
        }
        merged.put("confidence", Math.max(existingConfidence, incomingConfidence));
        evidenceBySlot.put(slot, merged);
    }

    private static double asConfidence(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return 0d;
    }
}
