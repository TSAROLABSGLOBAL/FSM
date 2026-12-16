package com.wfm.integrated.vision.job;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.vision.config.VisionRetentionProperties;
import com.wfm.integrated.vision.service.PhotoService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskPhotoRetentionJobTest {

    @Mock
    private PhotoService photoService;

    @Test
    void purgeExpiredPhotos_deletesPhotosOlderThanRetentionDays() {
        VisionRetentionProperties properties = new VisionRetentionProperties(true, 90, "0 0 3 * * *");
        TaskPhotoRetentionJob job = new TaskPhotoRetentionJob(properties, photoService);
        when(photoService.deletePhotosCreatedBefore(any(Instant.class))).thenReturn(3);

        Instant before = Instant.now().minus(90, ChronoUnit.DAYS);
        job.purgeExpiredPhotos();
        Instant after = Instant.now().minus(90, ChronoUnit.DAYS);

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(photoService).deletePhotosCreatedBefore(cutoff.capture());
        Instant value = cutoff.getValue();
        org.assertj.core.api.Assertions.assertThat(value).isBetween(before.minusSeconds(2), after.plusSeconds(2));
    }

    @Test
    void purgeExpiredPhotos_skipsWhenDisabled() {
        VisionRetentionProperties properties = new VisionRetentionProperties(false, 90, "0 0 3 * * *");
        TaskPhotoRetentionJob job = new TaskPhotoRetentionJob(properties, photoService);

        job.purgeExpiredPhotos();

        verify(photoService, never()).deletePhotosCreatedBefore(any());
    }
}
