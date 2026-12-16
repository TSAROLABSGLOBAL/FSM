package com.wfm.integrated.vision.quality;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Loads the OpenCV natives bundled in {@code org.openpnp:opencv} exactly once.
 *
 * <p>{@code loadLocally()} is used rather than {@code loadShared()} because the latter mutates
 * {@code ClassLoader.usr_paths} by reflection, which is blocked from JDK 12 onwards.
 */
final class OpenCvNativeLibrary {

    private static final Logger log = LoggerFactory.getLogger(OpenCvNativeLibrary.class);

    private static final boolean LOADED;
    private static final String VERSION;
    private static final String FAILURE;

    static {
        boolean loaded = false;
        String version = null;
        String failure = null;
        try {
            nu.pattern.OpenCV.loadLocally();
            version = org.opencv.core.Core.VERSION;
            loaded = true;
            log.info("OpenCV {} natives loaded — image quality checks enabled", version);
        } catch (Throwable t) {
            failure = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            log.warn(
                    "OpenCV natives unavailable ({}); falling back to the pure-Java image quality analyzer",
                    failure);
        }
        LOADED = loaded;
        VERSION = version;
        FAILURE = failure;
    }

    private OpenCvNativeLibrary() {}

    static boolean isLoaded() {
        return LOADED;
    }

    static String version() {
        return VERSION;
    }

    static String failure() {
        return FAILURE;
    }
}
