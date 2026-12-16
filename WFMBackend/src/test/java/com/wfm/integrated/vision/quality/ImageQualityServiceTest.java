package com.wfm.integrated.vision.quality;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.vision.web.dto.ImageQualityReportDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * End-to-end checks over the analyzer that the running configuration selects — OpenCV when its
 * natives load, the Java2D fallback otherwise — so the same assertions cover both code paths.
 */
class ImageQualityServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final ImageQualityService service = serviceWith(ImageQualityProperties.defaults());

    private ImageQualityService serviceWith(ImageQualityProperties properties) {
        return new ImageQualityService(
                properties,
                new ImageQualityEvaluator(),
                new OpenCvImageQualityAnalyzer(),
                new BufferedImageQualityAnalyzer(),
                objectMapper);
    }

    @Test
    void acceptsASharpWellExposedPhoto() {
        ImageQualityReportDto report = service.inspect(TestImages.png(TestImages.sharpTiles()), "ont_serial.png");

        assertThat(report.failureReasons()).isEmpty();
        assertThat(report.pass()).isTrue();
        assertThat(report.summary()).isEqualTo("Quality check success");
        assertThat(report.width()).isEqualTo(1280);
        assertThat(report.height()).isEqualTo(960);
        assertThat(report.analyzer()).isNotBlank();
    }

    @Test
    void rejectsABlurredPhoto() {
        ImageQualityReportDto report = service.inspect(TestImages.png(TestImages.blurred()), "ont_serial.png");

        assertThat(report.pass()).isFalse();
        assertThat(report.summary()).isEqualTo("Quality check failed");
        assertThat(report.failureReasons()).anySatisfy(reason -> assertThat(reason).startsWith("Blurred image"));
    }

    @Test
    void rejectsANearBlackPhotoWithSeveralReasons() {
        ImageQualityReportDto report = service.inspect(TestImages.png(TestImages.solid(2, 2, 2)), "dark.png");

        assertThat(report.pass()).isFalse();
        assertThat(report.failureReasons())
                .anySatisfy(reason -> assertThat(reason).startsWith("Image too dark"))
                .anySatisfy(reason -> assertThat(reason).startsWith("Underexposed"));
    }

    @Test
    void rejectsAFeaturelessFrame() {
        ImageQualityReportDto report = service.inspect(TestImages.png(TestImages.solid(128, 128, 128)), "flat.png");

        assertThat(report.pass()).isFalse();
        assertThat(report.failureReasons())
                .anySatisfy(reason -> assertThat(reason).startsWith("Blank or featureless image"));
    }

    @Test
    void rejectsAnUndersizedPhoto() {
        ImageQualityReportDto report =
                service.inspect(TestImages.png(TestImages.scaled(TestImages.sharpTiles(), 320, 240)), "small.png");

        assertThat(report.pass()).isFalse();
        assertThat(report.failureReasons())
                .anySatisfy(reason -> assertThat(reason).startsWith("Resolution too low (320x240)"));
    }

    @Test
    void rejectsATruncatedUploadAsCorrupted() {
        ImageQualityReportDto report = service.inspect(TestImages.truncatedJpeg(), "cut-short.jpg");

        assertThat(report.pass()).isFalse();
        assertThat(report.failureReasons()).first().asString().startsWith("Image corrupted");
        assertThat(report.width()).isNull();
    }

    @Test
    void rejectsBytesThatAreNotAnImage() {
        ImageQualityReportDto report = service.inspect(TestImages.garbage(8192), "notes.txt");

        assertThat(report.pass()).isFalse();
        assertThat(report.failureReasons()).first().asString().contains("not a recognised image");
    }

    @Test
    void returnsASkippedReportWhenTheGateIsDisabled() {
        ImageQualityService disabled = serviceWith(new ImageQualityProperties(
                false, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null));

        ImageQualityReportDto report = disabled.inspect(TestImages.png(TestImages.solid(2, 2, 2)), "dark.png");

        assertThat(disabled.isEnabled()).isFalse();
        assertThat(report.status()).isEqualTo("skipped");
        assertThat(report.pass()).isTrue();
    }

    @Test
    void doesNotBlockValidationWhenBlockingIsTurnedOff() {
        ImageQualityService nonBlocking = serviceWith(new ImageQualityProperties(
                null, false, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null));

        assertThat(nonBlocking.blocksOnFailure()).isFalse();
        assertThat(service.blocksOnFailure()).isTrue();
    }

    @Test
    void roundTripsTheReportThroughJson() {
        ImageQualityReportDto original = service.inspect(TestImages.png(TestImages.sharpTiles()), "ont_serial.png");

        String json = service.serialize(original);
        ImageQualityReportDto restored = service.deserialize(json);

        assertThat(json).contains("\"status\":\"pass\"");
        assertThat(restored).isNotNull();
        assertThat(restored.status()).isEqualTo("pass");
        assertThat(restored.checks()).hasSameSizeAs(original.checks());
        assertThat(restored.checkedAt()).isEqualTo(original.checkedAt());
        assertThat(service.deserialize(null)).isNull();
        assertThat(service.deserialize("not json")).isNull();
        assertThat(service.serialize(null)).isNull();
    }

    @Test
    void exposesQualityFactsToTheRuleEngine() {
        ImageQualityReportDto failed = service.inspect(TestImages.png(TestImages.blurred()), "ont_serial.png");

        Map<String, Object> facts = ImageQualityService.toRuleEngineFacts(failed);

        assertThat(facts).containsEntry("qualityPass", false).containsEntry("qualityStatus", "fail");
        assertThat(facts).containsKeys("blurVariance", "brightness", "noiseSigma", "failureReasons");
        assertThat((List<?>) facts.get("failureReasons")).isNotEmpty();
        assertThat(ImageQualityService.toRuleEngineFacts(null)).isEmpty();
    }

    @Test
    void namesTheActiveAnalyzer() {
        assertThat(service.analyzerId()).isIn("java2d-imageio", "opencv-" + openCvVersionOrNull());
    }

    private static String openCvVersionOrNull() {
        return new OpenCvImageQualityAnalyzer().isAvailable() ? OpenCvNativeLibrary.version() : null;
    }
}
