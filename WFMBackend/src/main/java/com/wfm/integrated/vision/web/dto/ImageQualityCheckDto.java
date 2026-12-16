package com.wfm.integrated.vision.web.dto;

/**
 * One quality gate result.
 *
 * @param id lower-camel identifier, e.g. {@code blur}
 * @param label human label, e.g. {@code Blur detection}
 * @param measured measured value, null when the check could not run
 * @param requirement the threshold in words, e.g. {@code >= 45.0}
 * @param reason failure reason shown to the technician; null when the check passed
 */
public record ImageQualityCheckDto(
        String id,
        String label,
        boolean pass,
        boolean skipped,
        Double measured,
        String requirement,
        String reason) {}
