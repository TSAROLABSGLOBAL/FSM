package com.wfm.integrated.vision.quality;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Thresholds for the OpenCV image-quality gate.
 *
 * <p>Blur, sharpness, contrast and noise are measured on a copy of the image scaled down to
 * {@link #workingMaxDimension()} pixels on its longest edge, so a single threshold set stays valid
 * across phone cameras with wildly different sensor resolutions.
 *
 * <p>Every component falls back to the shipped default when it is absent or non-positive, so a partial
 * or missing {@code wfm.vision.quality} block still yields a working gate rather than one with
 * zeroed-out thresholds.
 */
@ConfigurationProperties(prefix = "wfm.vision.quality")
public record ImageQualityProperties(
        Boolean enabled,
        /** When true a failed quality check blocks photo validation until the photo is replaced. */
        Boolean blockOnFailure,
        Integer workingMaxDimension,
        Integer minWidth,
        Integer minHeight,
        Double minMegapixels,
        /** Variance of the Laplacian; low values mean the image is out of focus or motion blurred. */
        Double minBlurVariance,
        /** Mean Sobel gradient magnitude (Tenengrad); low values mean soft, indistinct edges. */
        Double minSharpness,
        Double minBrightness,
        Double maxBrightness,
        /** Standard deviation of luminance. */
        Double minContrast,
        /** Robust noise estimate: 10th percentile of local standard deviation. */
        Double maxNoiseSigma,
        /** Per-channel standard deviation floor — catches blank frames and covered lenses. */
        Double minChannelStdDev,
        /** Max relative gap between a single channel mean and the overall mean (colour cast). */
        Double maxChannelDeviation,
        /** Mean HSV saturation floor. Only enforced when {@link #requireColor()} is true. */
        Double minSaturation,
        Boolean requireColor,
        /** Percentage of pixels crushed to black before the shot counts as underexposed. */
        Double maxShadowClipPercent,
        /** Percentage of pixels blown out to white before the shot counts as overexposed. */
        Double maxHighlightClipPercent) {

    public ImageQualityProperties {
        enabled = enabled == null || enabled;
        blockOnFailure = blockOnFailure == null || blockOnFailure;
        requireColor = requireColor != null && requireColor;
        workingMaxDimension = positive(workingMaxDimension, 1024);
        minWidth = positive(minWidth, 640);
        minHeight = positive(minHeight, 480);
        minMegapixels = positive(minMegapixels, 0.3);
        minBlurVariance = positive(minBlurVariance, 45.0);
        minSharpness = positive(minSharpness, 8.0);
        minBrightness = positive(minBrightness, 40.0);
        maxBrightness = positive(maxBrightness, 220.0);
        minContrast = positive(minContrast, 20.0);
        maxNoiseSigma = positive(maxNoiseSigma, 9.0);
        minChannelStdDev = positive(minChannelStdDev, 6.0);
        maxChannelDeviation = positive(maxChannelDeviation, 0.6);
        minSaturation = positive(minSaturation, 8.0);
        maxShadowClipPercent = positive(maxShadowClipPercent, 35.0);
        maxHighlightClipPercent = positive(maxHighlightClipPercent, 30.0);
    }

    /** Shipped defaults, used by unit tests and when the config block is absent. */
    public static ImageQualityProperties defaults() {
        return new ImageQualityProperties(
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null);
    }

    private static Integer positive(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static Double positive(Double value, double fallback) {
        return value == null || value <= 0 || value.isNaN() ? fallback : value;
    }
}
