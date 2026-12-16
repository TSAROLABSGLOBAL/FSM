package com.wfm.integrated.vision.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.wfm.integrated.vision.quality.BufferedImageQualityAnalyzer;
import com.wfm.integrated.vision.quality.ImageQualityEvaluator;
import com.wfm.integrated.vision.quality.ImageQualityProperties;
import com.wfm.integrated.vision.quality.ImageQualityService;
import com.wfm.integrated.vision.quality.OpenCvImageQualityAnalyzer;
import com.wfm.integrated.vision.quality.TestImages;
import com.wfm.integrated.vision.service.PhotoService;
import com.wfm.integrated.vision.service.PhotoValidationService;
import com.wfm.integrated.vision.service.TaskEvaluationService;
import com.wfm.integrated.vision.service.ValidationProfileService;
import com.wfm.integrated.vision.service.VisionHealthService;
import com.wfm.integrated.vision.web.dto.ImageQualityReportDto;
import com.wfm.integrated.vision.web.dto.VisionHealthResponse;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Covers the HTTP contract the mobile app relies on: multipart binding, the real quality pipeline, and
 * JSON shape (including the {@code Instant} timestamp).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VisionQualityCheckControllerTest {

    @Mock
    private VisionHealthService visionHealthService;

    @Mock
    private ValidationProfileService validationProfileService;

    @Mock
    private PhotoService photoService;

    @Mock
    private PhotoValidationService photoValidationService;

    @Mock
    private TaskEvaluationService taskEvaluationService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        // Mirror the Boot-managed mapper so Instant fields serialise as ISO strings, like they do at runtime.
        ObjectMapper objectMapper = new ObjectMapper()
                .findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        ImageQualityService imageQualityService = new ImageQualityService(
                ImageQualityProperties.defaults(),
                new ImageQualityEvaluator(),
                new OpenCvImageQualityAnalyzer(),
                new BufferedImageQualityAnalyzer(),
                objectMapper);
        VisionController controller = new VisionController(
                visionHealthService,
                validationProfileService,
                photoService,
                photoValidationService,
                taskEvaluationService,
                imageQualityService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    @Test
    void healthExposesDemoStubProviderId() throws Exception {
        when(visionHealthService.health())
                .thenReturn(new VisionHealthResponse(
                        "healthy",
                        "vision",
                        true,
                        "demo-stub",
                        3,
                        null,
                        Map.of("analyzer", "opencv")));

        mockMvc.perform(get("/api/v1/vision/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.providerId").value("demo-stub"))
                .andExpect(jsonPath("$.service").value("vision"));
    }

    @Test
    void qualityCheckReturnsAPassingReportForASharpPhoto() throws Exception {
        mockMvc.perform(multipart("/api/v1/vision/quality-check")
                        .file(new MockMultipartFile(
                                "file", "ont_serial.png", "image/png", TestImages.png(TestImages.sharpTiles()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pass").value(true))
                .andExpect(jsonPath("$.status").value("pass"))
                .andExpect(jsonPath("$.summary").value("Quality check success"))
                .andExpect(jsonPath("$.width").value(1280))
                .andExpect(jsonPath("$.height").value(960))
                .andExpect(jsonPath("$.failureReasons").isEmpty())
                .andExpect(jsonPath("$.checks.length()").value(9))
                .andExpect(jsonPath("$.checks[?(@.id == 'blur')].pass").value(true))
                .andExpect(jsonPath("$.metrics.blurVariance").exists())
                .andExpect(jsonPath("$.checkedAt").isString());
    }

    @Test
    void qualityCheckReportsBlurWithAReasonTheAppCanShow() throws Exception {
        mockMvc.perform(multipart("/api/v1/vision/quality-check")
                        .file(new MockMultipartFile(
                                "file", "ont_serial.png", "image/png", TestImages.png(TestImages.blurred()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pass").value(false))
                .andExpect(jsonPath("$.status").value("fail"))
                .andExpect(jsonPath("$.summary").value("Quality check failed"))
                .andExpect(jsonPath("$.checks[?(@.id == 'blur')].pass").value(false))
                .andExpect(jsonPath("$.failureReasons[0]").value(org.hamcrest.Matchers.startsWith("Blurred image")));
    }

    @Test
    void qualityCheckReportsCorruptionForATruncatedUpload() throws Exception {
        mockMvc.perform(multipart("/api/v1/vision/quality-check")
                        .file(new MockMultipartFile("file", "cut.jpg", "image/jpeg", TestImages.truncatedJpeg())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("fail"))
                .andExpect(jsonPath("$.checks[?(@.id == 'corruption')].pass").value(false))
                .andExpect(jsonPath("$.checks[?(@.id == 'blur')].skipped").value(true))
                .andExpect(
                        jsonPath("$.failureReasons[0]").value(org.hamcrest.Matchers.startsWith("Image corrupted")));
    }

    @Test
    void recheckDelegatesToThePhotoServiceAndReturnsTheStoredVerdict() throws Exception {
        ImageQualityReportDto stored =
                new ImageQualityEvaluator().corrupted("opencv-test", "The JPEG data is truncated.");
        when(photoService.recheckQuality(eq("photo-1"), any())).thenReturn(stored);

        mockMvc.perform(post("/api/v1/vision/photos/photo-1/quality-check"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("fail"))
                .andExpect(jsonPath("$.analyzer").value("opencv-test"));
    }

    @Test
    void deletePhotoFreesTheSlotForAReUpload() throws Exception {
        mockMvc.perform(delete("/api/v1/vision/photos/photo-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.photoId").value("photo-1"))
                .andExpect(jsonPath("$.deleted").value(true));

        verify(photoService).deletePhoto(eq("photo-1"), any());
    }
}
