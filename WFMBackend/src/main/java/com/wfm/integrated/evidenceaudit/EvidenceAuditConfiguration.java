package com.wfm.integrated.evidenceaudit;

import com.wfm.integrated.vision.service.TaskEvaluationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(EvidenceAuditProperties.class)
public class EvidenceAuditConfiguration {

    @Bean
    @ConditionalOnMissingBean(EvidenceAuditClient.class)
    EvidenceAuditClient evidenceAuditClient(
            EvidenceAuditProperties properties,
            TaskEvaluationService taskEvaluationService,
            RestClient.Builder restClientBuilder) {
        if (!properties.enabled()) {
            return new NoOpEvidenceAuditClient();
        }
        String provider = properties.provider().trim().toLowerCase();
        if ("http".equals(provider)) {
            return new HttpEvidenceAuditClient(restClientBuilder, properties.http());
        }
        return new LocalEvidenceAuditClient(taskEvaluationService);
    }
}
