package com.wfm.integrated.vision.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "task_photos")
public class TaskPhoto {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId = "default";

    @Column(name = "task_instance_id")
    private String taskInstanceId;

    @Column(name = "order_id")
    private String orderId;

    @Column(name = "capture_step")
    private int captureStep;

    @Column(name = "photo_type")
    private String photoType;

    @Column(name = "file_path")
    private String filePath;

    /** Filename the technician uploaded, before UUID-prefix storage sanitising. */
    @Column(name = "original_file_name")
    private String originalFileName;

    @Column(name = "content_hash")
    private String contentHash;

    @Column(name = "uploaded_by")
    private String uploadedBy;

    @Column(name = "uploaded_at")
    private Instant uploadedAt;

    /** Device shutter / pick time when provided by the client; falls back to {@link #uploadedAt}. */
    @Column(name = "captured_at")
    private Instant capturedAt;

    @Column(name = "gps_lat")
    private Double gpsLat;

    @Column(name = "gps_lng")
    private Double gpsLng;

    @Column(name = "file_size")
    private Long fileSize;

    private Integer width;

    private Integer height;

    /** {@code portrait} or {@code landscape}, derived from width/height when available. */
    private String orientation;

    /** Device / EXIF camera model stamped by the in-app capture flow. */
    @Column(name = "camera_model")
    private String cameraModel;

    private String status = "uploaded";

    /** {@code pass}, {@code fail} or {@code skipped} — see ImageQualityService. */
    @Column(name = "quality_status")
    private String qualityStatus;

    /** Serialised ImageQualityReportDto so failure reasons survive a client refresh. */
    @Column(name = "quality_report")
    private String qualityReport;

    @Column(name = "quality_checked_at")
    private Instant qualityCheckedAt;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
