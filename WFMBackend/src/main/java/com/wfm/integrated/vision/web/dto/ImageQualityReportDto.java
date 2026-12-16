package com.wfm.integrated.vision.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * OpenCV quality verdict for a single image.
 *
 * @param status {@code pass}, {@code fail} or {@code skipped}
 * @param summary headline shown next to the tick or cross
 * @param failureReasons short reasons like {@code Blurred image}, in the order they should be listed
 * @param metrics raw measurements, useful for tuning thresholds and for support tickets
 */
public record ImageQualityReportDto(
        boolean pass,
        String status,
        String summary,
        String analyzer,
        Integer width,
        Integer height,
        Double megapixels,
        List<ImageQualityCheckDto> checks,
        List<String> failureReasons,
        Map<String, Object> metrics,
        Instant checkedAt) {

    public boolean failed() {
        return "fail".equals(status);
    }
}
