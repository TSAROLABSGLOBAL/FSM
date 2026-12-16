package com.wfm.integrated.vision.web.dto;

import java.util.Map;

public record VisionHealthResponse(
        String status,
        String service,
        boolean demoMode,
        /** Active {@code VisionProvider} id — {@code demo-stub} until a pixel-reading provider is wired. */
        String providerId,
        int validationTasks,
        Map<String, Object> workOrder,
        /** {@code enabled} plus the active analyzer, so ops can confirm the OpenCV natives loaded. */
        Map<String, Object> imageQuality) {}
