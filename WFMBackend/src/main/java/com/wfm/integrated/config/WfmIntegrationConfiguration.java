package com.wfm.integrated.config;

import com.wfm.integrated.integration.inventory.config.InventoryProperties;
import com.wfm.integrated.notification.config.NotificationProperties;
import com.wfm.integrated.paperless.config.PaperlessProperties;
import com.wfm.integrated.process.evidence.EvidenceProperties;
import com.wfm.integrated.vision.config.VisionProperties;
import com.wfm.integrated.vision.config.VisionRetentionProperties;
import com.wfm.integrated.vision.quality.ImageQualityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({
    IntegrationProperties.class,
    NotificationProperties.class,
    PaperlessProperties.class,
    EvidenceProperties.class,
    InventoryProperties.class,
    VisionProperties.class,
    VisionRetentionProperties.class,
    ImageQualityProperties.class
})
public class WfmIntegrationConfiguration {

    @Bean
    RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }
}
