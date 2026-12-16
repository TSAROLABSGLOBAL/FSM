package com.wfm.integrated.vision.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Retention policy for uploaded task photos.
 *
 * <p>Photos with {@code created_at} older than {@link #retentionDays()} are deleted (DB row +
 * stored file) by {@code TaskPhotoRetentionJob}.
 */
@ConfigurationProperties(prefix = "wfm.vision.retention")
public record VisionRetentionProperties(Boolean enabled, Integer retentionDays, String cron) {

    public VisionRetentionProperties {
        enabled = enabled == null || enabled;
        retentionDays = retentionDays == null || retentionDays <= 0 ? 90 : retentionDays;
        if (cron == null || cron.isBlank()) {
            cron = "0 0 3 * * *";
        }
    }

    public boolean isEnabled() {
        return enabled;
    }
}
