package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/**
 * Photo-level evidence payload. GPS and capture metadata belong to the image, not the task —
 * technicians move between poles / meters / ONT installs while completing a job.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TaskPhotoResponse(
        String id,
        String taskInstanceId,
        int photoSlot,
        String photoType,
        String status,
        String originalFileName,
        String contentHash,
        Double gpsLat,
        Double gpsLng,
        Instant uploadedAt,
        Instant capturedAt,
        String orientation,
        String cameraModel,
        Long fileSize,
        Integer width,
        Integer height,
        String downloadUrl,
        ImageQualityReportDto qualityCheck) {}
