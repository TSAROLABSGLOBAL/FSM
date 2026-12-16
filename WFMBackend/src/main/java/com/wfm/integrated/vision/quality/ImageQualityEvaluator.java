package com.wfm.integrated.vision.quality;

import com.wfm.integrated.vision.web.dto.ImageQualityCheckDto;
import com.wfm.integrated.vision.web.dto.ImageQualityReportDto;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Turns raw {@link ImageQualityMeasurements} into a pass/fail report with technician-facing reasons. */
@Component
public class ImageQualityEvaluator {

    public static final String STATUS_PASS = "pass";
    public static final String STATUS_FAIL = "fail";
    public static final String STATUS_SKIPPED = "skipped";

    /** Report for an image that could not be decoded — every pixel check is skipped. */
    public ImageQualityReportDto corrupted(String analyzer, String detail) {
        List<ImageQualityCheckDto> checks = new ArrayList<>();
        checks.add(fail(ImageQualityCheckId.CORRUPTION, null, "decodable image", "Image corrupted — " + detail));
        for (ImageQualityCheckId id : ImageQualityCheckId.values()) {
            if (id != ImageQualityCheckId.CORRUPTION) {
                checks.add(skipped(id));
            }
        }
        return new ImageQualityReportDto(
                false,
                STATUS_FAIL,
                "Quality check failed",
                analyzer,
                null,
                null,
                null,
                checks,
                List.of("Image corrupted — " + detail),
                Map.of(),
                Instant.now());
    }

    /** Report for when the gate is switched off, so clients can tell "not checked" from "passed". */
    public ImageQualityReportDto skipped(String analyzer, String reason) {
        List<ImageQualityCheckDto> checks = new ArrayList<>();
        for (ImageQualityCheckId id : ImageQualityCheckId.values()) {
            checks.add(skipped(id));
        }
        return new ImageQualityReportDto(
                true, STATUS_SKIPPED, reason, analyzer, null, null, null, checks, List.of(), Map.of(), Instant.now());
    }

    /**
     * Synthetic all-green report for demo uploads. Used when {@code demoPass=true} so a rehearsal can
     * clear the OpenCV gate and continue into photo validation without depending on sample-image metrics.
     */
    public ImageQualityReportDto forcedPass(String analyzer) {
        List<ImageQualityCheckDto> checks = new ArrayList<>();
        for (ImageQualityCheckId id : ImageQualityCheckId.values()) {
            checks.add(pass(id, null, "demo pass"));
        }
        return new ImageQualityReportDto(
                true,
                STATUS_PASS,
                "Quality check success",
                analyzer,
                null,
                null,
                null,
                checks,
                List.of(),
                Map.of("demoForcedPass", true),
                Instant.now());
    }

    public ImageQualityReportDto evaluate(
            ImageQualityMeasurements measurements, ImageQualityProperties limits, String analyzer) {
        List<ImageQualityCheckDto> checks = new ArrayList<>();
        checks.add(pass(ImageQualityCheckId.CORRUPTION, null, "decodable image"));
        checks.add(resolution(measurements, limits));
        checks.add(blur(measurements, limits));
        checks.add(sharpness(measurements, limits));
        checks.add(brightness(measurements, limits));
        checks.add(contrast(measurements, limits));
        checks.add(noise(measurements, limits));
        checks.add(color(measurements, limits));
        checks.add(exposure(measurements, limits));

        List<String> failureReasons =
                checks.stream().filter(check -> !check.pass()).map(ImageQualityCheckDto::reason).toList();
        boolean allPassed = failureReasons.isEmpty();

        return new ImageQualityReportDto(
                allPassed,
                allPassed ? STATUS_PASS : STATUS_FAIL,
                allPassed ? "Quality check success" : "Quality check failed",
                analyzer,
                measurements.width(),
                measurements.height(),
                round(measurements.megapixels()),
                checks,
                failureReasons,
                metrics(measurements),
                Instant.now());
    }

    private static ImageQualityCheckDto resolution(ImageQualityMeasurements m, ImageQualityProperties limits) {
        String requirement = "at least " + limits.minWidth() + "x" + limits.minHeight() + " and "
                + round(limits.minMegapixels()) + " MP";
        boolean bigEnough = m.width() >= limits.minWidth()
                && m.height() >= limits.minHeight()
                && m.megapixels() >= limits.minMegapixels();
        if (bigEnough) {
            return pass(ImageQualityCheckId.RESOLUTION, m.megapixels(), requirement);
        }
        return fail(
                ImageQualityCheckId.RESOLUTION,
                m.megapixels(),
                requirement,
                "Resolution too low (" + m.width() + "x" + m.height() + ") — retake at a higher camera resolution");
    }

    private static ImageQualityCheckDto blur(ImageQualityMeasurements m, ImageQualityProperties limits) {
        String requirement = ">= " + round(limits.minBlurVariance());
        if (m.blurVariance() >= limits.minBlurVariance()) {
            return pass(ImageQualityCheckId.BLUR, m.blurVariance(), requirement);
        }
        return fail(
                ImageQualityCheckId.BLUR,
                m.blurVariance(),
                requirement,
                "Blurred image — hold the camera steady and let it focus before capturing");
    }

    private static ImageQualityCheckDto sharpness(ImageQualityMeasurements m, ImageQualityProperties limits) {
        String requirement = ">= " + round(limits.minSharpness());
        if (m.sharpness() >= limits.minSharpness()) {
            return pass(ImageQualityCheckId.SHARPNESS, m.sharpness(), requirement);
        }
        return fail(
                ImageQualityCheckId.SHARPNESS,
                m.sharpness(),
                requirement,
                "Image not sharp enough — move closer to the subject and refocus");
    }

    private static ImageQualityCheckDto brightness(ImageQualityMeasurements m, ImageQualityProperties limits) {
        String requirement = round(limits.minBrightness()) + " - " + round(limits.maxBrightness());
        if (m.brightness() < limits.minBrightness()) {
            return fail(
                    ImageQualityCheckId.BRIGHTNESS,
                    m.brightness(),
                    requirement,
                    "Image too dark — switch on a light or use the camera flash");
        }
        if (m.brightness() > limits.maxBrightness()) {
            return fail(
                    ImageQualityCheckId.BRIGHTNESS,
                    m.brightness(),
                    requirement,
                    "Image too bright — move out of direct light or turn the flash off");
        }
        return pass(ImageQualityCheckId.BRIGHTNESS, m.brightness(), requirement);
    }

    private static ImageQualityCheckDto contrast(ImageQualityMeasurements m, ImageQualityProperties limits) {
        String requirement = ">= " + round(limits.minContrast());
        if (m.contrast() >= limits.minContrast()) {
            return pass(ImageQualityCheckId.CONTRAST, m.contrast(), requirement);
        }
        return fail(
                ImageQualityCheckId.CONTRAST,
                m.contrast(),
                requirement,
                "Low contrast — the subject is washed out and hard to read");
    }

    private static ImageQualityCheckDto noise(ImageQualityMeasurements m, ImageQualityProperties limits) {
        String requirement = "<= " + round(limits.maxNoiseSigma());
        if (m.noiseSigma() <= limits.maxNoiseSigma()) {
            return pass(ImageQualityCheckId.NOISE, m.noiseSigma(), requirement);
        }
        return fail(
                ImageQualityCheckId.NOISE,
                m.noiseSigma(),
                requirement,
                "Grainy/noisy image — improve the lighting instead of zooming in");
    }

    private static ImageQualityCheckDto color(ImageQualityMeasurements m, ImageQualityProperties limits) {
        String requirement = "channel spread >= " + round(limits.minChannelStdDev()) + ", cast <= "
                + round(limits.maxChannelDeviation());
        if (m.minChannelStdDev() < limits.minChannelStdDev()) {
            return fail(
                    ImageQualityCheckId.COLOR,
                    m.minChannelStdDev(),
                    requirement,
                    "Blank or featureless image — check the lens is not covered and retake");
        }
        if (m.maxChannelDeviation() > limits.maxChannelDeviation()) {
            return fail(
                    ImageQualityCheckId.COLOR,
                    m.maxChannelDeviation(),
                    requirement,
                    "Strong colour cast — an unnatural tint covers the whole image");
        }
        if (limits.requireColor() && m.meanSaturation() < limits.minSaturation()) {
            return fail(
                    ImageQualityCheckId.COLOR,
                    m.meanSaturation(),
                    "saturation >= " + round(limits.minSaturation()),
                    "Image is not in colour — a colour photo is required for this check");
        }
        return pass(ImageQualityCheckId.COLOR, m.minChannelStdDev(), requirement);
    }

    private static ImageQualityCheckDto exposure(ImageQualityMeasurements m, ImageQualityProperties limits) {
        String requirement = "shadow clip <= " + round(limits.maxShadowClipPercent()) + "%, highlight clip <= "
                + round(limits.maxHighlightClipPercent()) + "%";
        if (m.highlightClipPercent() > limits.maxHighlightClipPercent()) {
            return fail(
                    ImageQualityCheckId.EXPOSURE,
                    m.highlightClipPercent(),
                    requirement,
                    "Overexposed — " + Math.round(m.highlightClipPercent()) + "% of the frame is blown out to white");
        }
        if (m.shadowClipPercent() > limits.maxShadowClipPercent()) {
            return fail(
                    ImageQualityCheckId.EXPOSURE,
                    m.shadowClipPercent(),
                    requirement,
                    "Underexposed — " + Math.round(m.shadowClipPercent()) + "% of the frame is crushed to black");
        }
        return pass(ImageQualityCheckId.EXPOSURE, m.highlightClipPercent(), requirement);
    }

    private static Map<String, Object> metrics(ImageQualityMeasurements m) {
        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("width", m.width());
        metrics.put("height", m.height());
        metrics.put("channels", m.channels());
        metrics.put("megapixels", round(m.megapixels()));
        metrics.put("blurVariance", round(m.blurVariance()));
        metrics.put("sharpness", round(m.sharpness()));
        metrics.put("brightness", round(m.brightness()));
        metrics.put("contrast", round(m.contrast()));
        metrics.put("noiseSigma", round(m.noiseSigma()));
        metrics.put("meanSaturation", round(m.meanSaturation()));
        metrics.put("minChannelStdDev", round(m.minChannelStdDev()));
        metrics.put("maxChannelDeviation", round(m.maxChannelDeviation()));
        metrics.put("shadowClipPercent", round(m.shadowClipPercent()));
        metrics.put("highlightClipPercent", round(m.highlightClipPercent()));
        return metrics;
    }

    private static ImageQualityCheckDto pass(ImageQualityCheckId id, Double measured, String requirement) {
        return new ImageQualityCheckDto(id.id(), id.label(), true, false, round(measured), requirement, null);
    }

    private static ImageQualityCheckDto fail(
            ImageQualityCheckId id, Double measured, String requirement, String reason) {
        return new ImageQualityCheckDto(id.id(), id.label(), false, false, round(measured), requirement, reason);
    }

    private static ImageQualityCheckDto skipped(ImageQualityCheckId id) {
        return new ImageQualityCheckDto(id.id(), id.label(), true, true, null, null, null);
    }

    private static Double round(Double value) {
        return value == null || value.isNaN() || value.isInfinite() ? null : Math.round(value * 100d) / 100d;
    }

    private static double round(double value) {
        return Double.isNaN(value) || Double.isInfinite(value) ? 0d : Math.round(value * 100d) / 100d;
    }
}
