package com.wfm.integrated.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wfm.integrated.vision.provider.DemoVisionProvider;
import com.wfm.integrated.vision.provider.VisionProvider;
import com.wfm.integrated.vision.quality.ImageQualityService;
import com.wfm.integrated.vision.web.dto.VisionHealthResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VisionHealthServiceTest {

    @Mock
    private VisionConfigService visionConfigService;

    @Mock
    private ImageQualityService imageQualityService;

    @Mock
    private VisionProvider visionProvider;

    @Test
    void healthExposesDemoStubProviderId() {
        when(visionProvider.providerId()).thenReturn(DemoVisionProvider.PROVIDER_ID);
        when(visionConfigService.isDemoMode()).thenReturn(true);
        when(visionConfigService.countValidationTasks()).thenReturn(3);
        when(visionConfigService.getWorkOrderMetadata()).thenReturn(Map.of());
        when(imageQualityService.isEnabled()).thenReturn(true);
        when(imageQualityService.blocksOnFailure()).thenReturn(true);
        when(imageQualityService.analyzerId()).thenReturn("opencv");

        VisionHealthService service =
                new VisionHealthService(visionConfigService, imageQualityService, visionProvider);

        VisionHealthResponse health = service.health();

        assertThat(health.providerId()).isEqualTo("demo-stub");
        assertThat(health.status()).isEqualTo("healthy");
        assertThat(health.service()).isEqualTo("vision");
        assertThat(health.demoMode()).isTrue();
        assertThat(health.imageQuality()).containsEntry("analyzer", "opencv");
    }
}
