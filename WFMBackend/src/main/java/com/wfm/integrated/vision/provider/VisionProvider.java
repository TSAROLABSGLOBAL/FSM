package com.wfm.integrated.vision.provider;

import com.wfm.integrated.vision.engine.EngineType;
import java.util.Map;
import java.util.Set;

public interface VisionProvider {

    String providerId();

    Map<String, Object> analyze(
            String photoType,
            byte[] imageBytes,
            Set<EngineType> enginesNeeded);

    default Map<String, Object> analyze(
            String photoType,
            byte[] imageBytes,
            Set<EngineType> enginesNeeded,
            boolean failScenario) {
        return analyze(photoType, imageBytes, enginesNeeded);
    }

    /**
     * Demo/filename-aware analysis. Default delegates to {@link #analyze(String, byte[], Set, boolean)}.
     */
    default Map<String, Object> analyze(
            String photoType,
            byte[] imageBytes,
            Set<EngineType> enginesNeeded,
            boolean failScenario,
            String filePath) {
        return analyze(photoType, imageBytes, enginesNeeded, failScenario);
    }
}
