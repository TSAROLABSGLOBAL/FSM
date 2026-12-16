package com.wfm.integrated.vision.job;

import com.wfm.integrated.vision.config.VisionRetentionProperties;
import com.wfm.integrated.vision.service.PhotoService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically purges {@code task_photos} older than the configured retention window
 * (default 90 days from {@code created_at}).
 */
@Component
public class TaskPhotoRetentionJob {

    private static final Logger log = LoggerFactory.getLogger(TaskPhotoRetentionJob.class);

    private final VisionRetentionProperties retentionProperties;
    private final PhotoService photoService;

    public TaskPhotoRetentionJob(VisionRetentionProperties retentionProperties, PhotoService photoService) {
        this.retentionProperties = retentionProperties;
        this.photoService = photoService;
    }

    @Scheduled(cron = "${wfm.vision.retention.cron:0 0 3 * * *}")
    public void purgeExpiredPhotos() {
        if (!retentionProperties.isEnabled()) {
            log.debug("Task photo retention job skipped (wfm.vision.retention.enabled=false)");
            return;
        }

        Instant cutoff = Instant.now().minus(retentionProperties.retentionDays(), ChronoUnit.DAYS);
        log.info(
                "Running task photo retention purge (retentionDays={}, cutoff={})",
                retentionProperties.retentionDays(),
                cutoff);
        int deleted = photoService.deletePhotosCreatedBefore(cutoff);
        log.info("Task photo retention purge finished; deleted={}", deleted);
    }
}
