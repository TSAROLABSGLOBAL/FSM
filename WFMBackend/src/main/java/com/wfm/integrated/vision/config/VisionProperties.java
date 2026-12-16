package com.wfm.integrated.vision.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wfm.vision")
public record VisionProperties(boolean demoMode, String configDir, String photoStorageDir) {

    public VisionProperties {
        if (configDir == null || configDir.isBlank()) {
            configDir = "classpath:vision/";
        }
        if (!demoMode && !hasPhotoStorageDir(photoStorageDir)) {
            throw new IllegalStateException(
                    "wfm.vision.photo-storage-dir (WFM_VISION_PHOTO_DIR) must be set when vision demo mode is off. "
                            + "java.io.tmpdir is not used: it is lost on restart and is not shared across instances.");
        }
    }

    public boolean hasPhotoStorageDir() {
        return hasPhotoStorageDir(photoStorageDir);
    }

    private static boolean hasPhotoStorageDir(String photoStorageDir) {
        return photoStorageDir != null && !photoStorageDir.isBlank();
    }
}
