package com.wfm.integrated.vision.quality;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.vision.web.dto.ImageQualityReportDto;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Entry point for the image quality gate.
 *
 * <p>Runs the nine checks in one pass over the image: structural integrity first, then the OpenCV
 * measurements, then threshold evaluation. Analysis never throws — an unexpected failure downgrades to
 * a skipped report so a quality problem can never stop a technician from uploading evidence.
 */
@Service
public class ImageQualityService {

    private static final Logger log = LoggerFactory.getLogger(ImageQualityService.class);

    private final ImageQualityProperties properties;
    private final ImageQualityEvaluator evaluator;
    private final ImageQualityAnalyzer analyzer;
    private final ObjectMapper objectMapper;

    public ImageQualityService(
            ImageQualityProperties properties,
            ImageQualityEvaluator evaluator,
            OpenCvImageQualityAnalyzer openCvAnalyzer,
            BufferedImageQualityAnalyzer fallbackAnalyzer,
            ObjectMapper objectMapper) {
        this.properties = properties;
        this.evaluator = evaluator;
        this.analyzer = openCvAnalyzer.isAvailable() ? openCvAnalyzer : fallbackAnalyzer;
        this.objectMapper = objectMapper;
    }

    public String analyzerId() {
        return analyzer.analyzerId();
    }

    public boolean isEnabled() {
        return properties.enabled();
    }

    /** True when a failed report should stop the photo from reaching photo validation. */
    public boolean blocksOnFailure() {
        return properties.blockOnFailure();
    }

    /** All-green report used by demo uploads / demo-approve so OpenCV never blocks a rehearsal. */
    public ImageQualityReportDto forcedPass() {
        return evaluator.forcedPass(analyzer.analyzerId());
    }

    public ImageQualityReportDto inspect(byte[] bytes, String fileName) {
        if (!properties.enabled()) {
            return evaluator.skipped(analyzer.analyzerId(), "Quality checks are disabled");
        }

        ImageIntegrity.Result integrity = ImageIntegrity.inspect(bytes, fileName);
        if (!integrity.intact()) {
            return evaluator.corrupted(analyzer.analyzerId(), integrity.reason());
        }

        try {
            ImageQualityMeasurements measurements = analyzer.measure(bytes, properties);
            return evaluator.evaluate(measurements, properties, analyzer.analyzerId());
        } catch (ImageQualityAnalyzer.ImageDecodeException e) {
            return evaluator.corrupted(analyzer.analyzerId(), e.getMessage());
        } catch (RuntimeException | LinkageError e) {
            log.warn("Image quality analysis failed for {} — reporting as skipped", fileName, e);
            return evaluator.skipped(analyzer.analyzerId(), "Quality check could not run on this image");
        }
    }

    /**
     * Facts consumed by the {@code OPENCV_QUALITY_PASS} rule operator under {@code metadata.opencv}.
     */
    public static Map<String, Object> toRuleEngineFacts(ImageQualityReportDto report) {
        if (report == null) {
            return Map.of();
        }
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("qualityPass", report.pass());
        facts.put("qualityStatus", report.status());
        facts.put("analyzer", report.analyzer());
        facts.put("failureReasons", report.failureReasons() != null ? report.failureReasons() : List.of());
        if (report.metrics() != null) {
            facts.putAll(report.metrics());
        }
        return facts;
    }

    public String serialize(ImageQualityReportDto report) {
        if (report == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(report);
        } catch (Exception e) {
            log.warn("Could not serialise the image quality report", e);
            return null;
        }
    }

    public ImageQualityReportDto deserialize(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, ImageQualityReportDto.class);
        } catch (Exception e) {
            log.warn("Could not read the stored image quality report", e);
            return null;
        }
    }
}
