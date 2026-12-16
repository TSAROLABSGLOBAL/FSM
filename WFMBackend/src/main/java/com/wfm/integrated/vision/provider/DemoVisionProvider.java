package com.wfm.integrated.vision.provider;

import com.wfm.integrated.vision.engine.EngineType;
import com.wfm.integrated.vision.service.VisionConfigService;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Demo stub — returns configured facts by {@code photoType} and does not read image pixels.
 *
 * <p>{@link #PROVIDER_ID} is exposed on {@code GET /api/v1/vision/health} and in the UI so this
 * path is not mistaken for AI validation. Wire a pixel-reading {@link VisionProvider} before
 * describing the pipeline as AI.
 */
@Component
public class DemoVisionProvider implements VisionProvider {

    public static final String PROVIDER_ID = "demo-stub";

    private final VisionConfigService visionConfigService;

    public DemoVisionProvider(VisionConfigService visionConfigService) {
        this.visionConfigService = visionConfigService;
    }

    @Override
    public String providerId() {
        return PROVIDER_ID;
    }

    @Override
    public Map<String, Object> analyze(
            String photoType, byte[] imageBytes, Set<EngineType> enginesNeeded, boolean failScenario) {
        return analyze(photoType, imageBytes, enginesNeeded, failScenario, null);
    }

    @Override
    public Map<String, Object> analyze(
            String photoType,
            byte[] imageBytes,
            Set<EngineType> enginesNeeded,
            boolean failScenario,
            String filePath) {
        Map<String, Object> stub =
                new LinkedHashMap<>(visionConfigService.getAnalysisStub(photoType, failScenario));
        stub.put("providerId", providerId());
        stub.put("demoScenario", failScenario ? "fail" : "pass");
        stub.put("imageBytesReceived", imageBytes != null ? imageBytes.length : 0);
        stub.put("sampleImageMatched", !failScenario);
        if (filePath != null && !filePath.isBlank()) {
            stub.put("uploadedFileName", VisionConfigService.extractOriginalFileName(filePath));
        }
        if (enginesNeeded != null && !enginesNeeded.isEmpty()) {
            stub.put("enginesRequested", enginesNeeded.stream().map(Enum::name).toList());
        }
        return stub;
    }

    @Override
    public Map<String, Object> analyze(String photoType, byte[] imageBytes, Set<EngineType> enginesNeeded) {
        return analyze(photoType, imageBytes, enginesNeeded, false);
    }
}
