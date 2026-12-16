package com.wfm.integrated.vision.quality;

/**
 * Raw numbers produced by an {@link ImageQualityAnalyzer}. Interpretation against thresholds
 * happens in {@link ImageQualityEvaluator} so the analyzer stays a pure measurement step.
 */
public record ImageQualityMeasurements(
        int width,
        int height,
        int channels,
        double blurVariance,
        double sharpness,
        double brightness,
        double contrast,
        double noiseSigma,
        double meanSaturation,
        double minChannelStdDev,
        double maxChannelDeviation,
        double shadowClipPercent,
        double highlightClipPercent) {

    public double megapixels() {
        return (width * (double) height) / 1_000_000d;
    }
}
