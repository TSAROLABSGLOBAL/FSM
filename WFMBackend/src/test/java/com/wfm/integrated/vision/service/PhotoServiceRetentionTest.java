package com.wfm.integrated.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.vision.config.VisionProperties;
import com.wfm.integrated.vision.domain.TaskPhoto;
import com.wfm.integrated.vision.quality.BufferedImageQualityAnalyzer;
import com.wfm.integrated.vision.quality.ImageQualityEvaluator;
import com.wfm.integrated.vision.quality.ImageQualityProperties;
import com.wfm.integrated.vision.quality.ImageQualityService;
import com.wfm.integrated.vision.quality.OpenCvImageQualityAnalyzer;
import com.wfm.integrated.vision.repository.TaskPhotoRepository;
import com.wfm.integrated.vision.support.VisionTaskSupport;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class PhotoServiceRetentionTest {

    @Mock
    private VisionTaskSupport visionTaskSupport;

    @Mock
    private VisionConfigService visionConfigService;

    @Mock
    private TaskPhotoRepository taskPhotoRepository;

    @TempDir
    Path tempDir;

    private PhotoService photoService;

    @BeforeEach
    void setUp() {
        ImageQualityService imageQualityService = new ImageQualityService(
                ImageQualityProperties.defaults(),
                new ImageQualityEvaluator(),
                new OpenCvImageQualityAnalyzer(),
                new BufferedImageQualityAnalyzer(),
                new ObjectMapper().findAndRegisterModules());
        photoService = new PhotoService(
                visionTaskSupport,
                visionConfigService,
                taskPhotoRepository,
                imageQualityService,
                new VisionProperties(true, "classpath:vision/", tempDir.toString()));
    }

    @Test
    void deletePhotosCreatedBefore_removesFilesDependentsAndRows() throws Exception {
        Path file = tempDir.resolve("old-photo.jpg");
        Files.writeString(file, "photo-bytes");

        TaskPhoto photo = new TaskPhoto();
        photo.setId("photo-1");
        photo.setFilePath(file.toString());
        photo.setCreatedAt(Instant.now().minus(100, ChronoUnit.DAYS));

        Instant cutoff = Instant.now().minus(90, ChronoUnit.DAYS);
        when(taskPhotoRepository.findByCreatedAtBefore(eq(cutoff), any(Pageable.class)))
                .thenReturn(List.of(photo))
                .thenReturn(List.of());

        int deleted = photoService.deletePhotosCreatedBefore(cutoff);

        assertThat(deleted).isEqualTo(1);
        assertThat(Files.exists(file)).isFalse();
        verify(taskPhotoRepository).deletePhotoAnalysesByPhotoIds(List.of("photo-1"));
        verify(taskPhotoRepository).deleteEvidenceByPhotoIds(List.of("photo-1"));
        verify(taskPhotoRepository).deleteAllInBatch(List.of(photo));
    }

    @Test
    void deletePhotosCreatedBefore_noopWhenNothingExpired() {
        Instant cutoff = Instant.now().minus(90, ChronoUnit.DAYS);
        when(taskPhotoRepository.findByCreatedAtBefore(eq(cutoff), any(Pageable.class))).thenReturn(List.of());

        int deleted = photoService.deletePhotosCreatedBefore(cutoff);

        assertThat(deleted).isZero();
        verify(taskPhotoRepository, never()).deletePhotoAnalysesByPhotoIds(anyCollection());
        verify(taskPhotoRepository, never()).deleteAllInBatch(anyCollection());
    }
}
