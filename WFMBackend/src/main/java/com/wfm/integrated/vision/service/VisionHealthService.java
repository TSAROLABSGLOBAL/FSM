package com.wfm.integrated.vision.service;

import com.wfm.integrated.vision.provider.VisionProvider;
import com.wfm.integrated.vision.quality.ImageQualityService;
import com.wfm.integrated.vision.web.dto.VisionHealthResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class VisionHealthService {

    private final VisionConfigService visionConfigService;
    private final ImageQualityService imageQualityService;
    private final VisionProvider visionProvider;

    public VisionHealthService(
            VisionConfigService visionConfigService,
            ImageQualityService imageQualityService,
            VisionProvider visionProvider) {
        this.visionConfigService = visionConfigService;
        this.imageQualityService = imageQualityService;
        this.visionProvider = visionProvider;
    }

    public VisionHealthResponse health() {
        Map<String, Object> workOrder = visionConfigService.getWorkOrderMetadata();
        Map<String, Object> imageQuality = new LinkedHashMap<>();
        imageQuality.put("enabled", imageQualityService.isEnabled());
        imageQuality.put("blocksOnFailure", imageQualityService.blocksOnFailure());
        imageQuality.put("analyzer", imageQualityService.analyzerId());
        return new VisionHealthResponse(
                "healthy",
                "vision",
                visionConfigService.isDemoMode(),
                visionProvider.providerId(),
                visionConfigService.countValidationTasks(),
                workOrder.isEmpty() ? null : workOrder,
                imageQuality);
    }
}
