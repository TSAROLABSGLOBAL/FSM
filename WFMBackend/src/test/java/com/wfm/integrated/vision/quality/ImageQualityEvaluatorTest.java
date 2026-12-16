package com.wfm.integrated.vision.quality;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.vision.web.dto.ImageQualityCheckDto;
import com.wfm.integrated.vision.web.dto.ImageQualityReportDto;
import org.junit.jupiter.api.Test;

class ImageQualityEvaluatorTest {

    private final ImageQualityEvaluator evaluator = new ImageQualityEvaluator();
    private final ImageQualityProperties limits = ImageQualityProperties.defaults();

    @Test
    void passesWhenEveryMeasurementIsWithinLimits() {
        ImageQualityReportDto report = evaluator.evaluate(good().build(), limits, "opencv-test");

        assertThat(report.pass()).isTrue();
        assertThat(report.status()).isEqualTo("pass");
        assertThat(report.summary()).isEqualTo("Quality check success");
        assertThat(report.failureReasons()).isEmpty();
        assertThat(report.checks()).hasSize(ImageQualityCheckId.values().length);
        assertThat(report.checks()).allMatch(ImageQualityCheckDto::pass);
        assertThat(report.megapixels()).isEqualTo(2.0);
        assertThat(report.metrics()).containsEntry("brightness", 120.0).containsEntry("blurVariance", 300.0);
    }

    @Test
    void failsBlurCheckForAnOutOfFocusImage() {
        ImageQualityReportDto report = evaluator.evaluate(good().blurVariance(12).build(), limits, "opencv-test");

        assertThat(report.pass()).isFalse();
        assertThat(report.status()).isEqualTo("fail");
        assertThat(report.summary()).isEqualTo("Quality check failed");
        assertThat(report.failureReasons()).hasSize(1).first().asString().startsWith("Blurred image");
        assertThat(checkFor(report, ImageQualityCheckId.BLUR).measured()).isEqualTo(12.0);
        assertThat(checkFor(report, ImageQualityCheckId.BLUR).requirement()).isEqualTo(">= 45.0");
    }

    @Test
    void failsSharpnessCheckForSoftEdges() {
        ImageQualityReportDto report = evaluator.evaluate(good().sharpness(3).build(), limits, "opencv-test");

        assertThat(report.failureReasons()).first().asString().startsWith("Image not sharp enough");
    }

    @Test
    void distinguishesTooDarkFromTooBright() {
        assertThat(evaluator.evaluate(good().brightness(12).build(), limits, "x").failureReasons())
                .first()
                .asString()
                .startsWith("Image too dark");
        assertThat(evaluator.evaluate(good().brightness(245).build(), limits, "x").failureReasons())
                .first()
                .asString()
                .startsWith("Image too bright");
    }

    @Test
    void failsContrastAndNoiseChecks() {
        assertThat(evaluator.evaluate(good().contrast(4).build(), limits, "x").failureReasons())
                .first()
                .asString()
                .startsWith("Low contrast");
        assertThat(evaluator.evaluate(good().noiseSigma(22).build(), limits, "x").failureReasons())
                .first()
                .asString()
                .startsWith("Grainy/noisy image");
    }

    @Test
    void failsResolutionCheckAndNamesTheActualSize() {
        ImageQualityReportDto report = evaluator.evaluate(good().width(320).height(240).build(), limits, "x");

        assertThat(report.failureReasons()).first().asString().contains("320x240");
    }

    @Test
    void failsColorCheckForFeaturelessFrames() {
        assertThat(evaluator.evaluate(good().minChannelStdDev(0.4).build(), limits, "x").failureReasons())
                .first()
                .asString()
                .startsWith("Blank or featureless image");
    }

    @Test
    void failsColorCheckForAStrongCast() {
        assertThat(evaluator.evaluate(good().maxChannelDeviation(0.9).build(), limits, "x").failureReasons())
                .first()
                .asString()
                .startsWith("Strong colour cast");
    }

    @Test
    void enforcesSaturationOnlyWhenColorIsRequired() {
        ImageQualityMeasurements greyscale = good().meanSaturation(1).build();

        assertThat(evaluator.evaluate(greyscale, limits, "x").pass()).isTrue();

        ImageQualityProperties colorRequired = new ImageQualityProperties(
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, true, null,
                null);
        assertThat(evaluator.evaluate(greyscale, colorRequired, "x").failureReasons())
                .first()
                .asString()
                .startsWith("Image is not in colour");
    }

    @Test
    void reportsOverExposureAheadOfUnderExposure() {
        ImageQualityReportDto report =
                evaluator.evaluate(good().highlightClipPercent(48).shadowClipPercent(60).build(), limits, "x");

        assertThat(report.failureReasons()).hasSize(1).first().asString().startsWith("Overexposed — 48%");
    }

    @Test
    void reportsUnderExposure() {
        assertThat(evaluator.evaluate(good().shadowClipPercent(72).build(), limits, "x").failureReasons())
                .first()
                .asString()
                .startsWith("Underexposed — 72%");
    }

    @Test
    void collectsEveryFailingReason() {
        ImageQualityReportDto report = evaluator.evaluate(
                good().blurVariance(1).sharpness(1).brightness(2).contrast(1).build(), limits, "x");

        assertThat(report.failureReasons()).hasSize(4);
        assertThat(report.pass()).isFalse();
    }

    @Test
    void corruptedReportSkipsEveryPixelCheck() {
        ImageQualityReportDto report = evaluator.corrupted("opencv-test", "The JPEG data is truncated.");

        assertThat(report.pass()).isFalse();
        assertThat(report.failed()).isTrue();
        assertThat(report.failureReasons()).containsExactly("Image corrupted — The JPEG data is truncated.");
        assertThat(checkFor(report, ImageQualityCheckId.CORRUPTION).skipped()).isFalse();
        assertThat(checkFor(report, ImageQualityCheckId.BLUR).skipped()).isTrue();
    }

    @Test
    void skippedReportPassesWithoutClaimingTheImageWasChecked() {
        ImageQualityReportDto report = evaluator.skipped("opencv-test", "Quality checks are disabled");

        assertThat(report.pass()).isTrue();
        assertThat(report.status()).isEqualTo("skipped");
        assertThat(report.failed()).isFalse();
        assertThat(report.checks()).allMatch(ImageQualityCheckDto::skipped);
    }

    @Test
    void forcedPassMarksEveryCheckSuccessfulForDemoUploads() {
        ImageQualityReportDto report = evaluator.forcedPass("demo");

        assertThat(report.pass()).isTrue();
        assertThat(report.status()).isEqualTo("pass");
        assertThat(report.summary()).isEqualTo("Quality check success");
        assertThat(report.failureReasons()).isEmpty();
        assertThat(report.checks()).hasSize(ImageQualityCheckId.values().length);
        assertThat(report.checks()).allMatch(check -> check.pass() && !check.skipped());
        assertThat(report.metrics()).containsEntry("demoForcedPass", true);
    }

    @Test
    void exposesLowerCamelCheckIdsForTheClient() {
        assertThat(ImageQualityCheckId.BLUR.id()).isEqualTo("blur");
        assertThat(ImageQualityCheckId.CORRUPTION.id()).isEqualTo("corruption");
        assertThat(ImageQualityCheckId.COLOR.label()).isEqualTo("Color validation");
    }

    private static ImageQualityCheckDto checkFor(ImageQualityReportDto report, ImageQualityCheckId id) {
        return report.checks().stream()
                .filter(check -> check.id().equals(id.id()))
                .findFirst()
                .orElseThrow();
    }

    private static Builder good() {
        return new Builder();
    }

    /** Mutable builder starting from measurements that clear every default threshold. */
    private static final class Builder {
        private int width = 1600;
        private int height = 1250;
        private double blurVariance = 300;
        private double sharpness = 25;
        private double brightness = 120;
        private double contrast = 45;
        private double noiseSigma = 1.5;
        private double meanSaturation = 90;
        private double minChannelStdDev = 40;
        private double maxChannelDeviation = 0.05;
        private double shadowClipPercent = 0.5;
        private double highlightClipPercent = 0.5;

        Builder width(int value) {
            this.width = value;
            return this;
        }

        Builder height(int value) {
            this.height = value;
            return this;
        }

        Builder blurVariance(double value) {
            this.blurVariance = value;
            return this;
        }

        Builder sharpness(double value) {
            this.sharpness = value;
            return this;
        }

        Builder brightness(double value) {
            this.brightness = value;
            return this;
        }

        Builder contrast(double value) {
            this.contrast = value;
            return this;
        }

        Builder noiseSigma(double value) {
            this.noiseSigma = value;
            return this;
        }

        Builder meanSaturation(double value) {
            this.meanSaturation = value;
            return this;
        }

        Builder minChannelStdDev(double value) {
            this.minChannelStdDev = value;
            return this;
        }

        Builder maxChannelDeviation(double value) {
            this.maxChannelDeviation = value;
            return this;
        }

        Builder shadowClipPercent(double value) {
            this.shadowClipPercent = value;
            return this;
        }

        Builder highlightClipPercent(double value) {
            this.highlightClipPercent = value;
            return this;
        }

        ImageQualityMeasurements build() {
            return new ImageQualityMeasurements(
                    width,
                    height,
                    3,
                    blurVariance,
                    sharpness,
                    brightness,
                    contrast,
                    noiseSigma,
                    meanSaturation,
                    minChannelStdDev,
                    maxChannelDeviation,
                    shadowClipPercent,
                    highlightClipPercent);
        }
    }
}
