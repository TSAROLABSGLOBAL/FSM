package com.wfm.integrated.integration.planning;

import com.wfm.integrated.config.PlanningIntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class PlanningSystemConfiguration {

    @Bean
    @ConditionalOnProperty(
            prefix = "wfm.integration.planning",
            name = "provider",
            havingValue = "noop",
            matchIfMissing = true)
    PlanningSystem noOpPlanningSystem() {
        return new NoOpPlanningSystem();
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "wfm.integration.planning",
            name = "provider",
            havingValue = "http")
    PlanningSystem httpPlanningSystem(
            PlanningIntegrationProperties properties, RestClient.Builder restClientBuilder) {
        return new HttpPlanningSystem(
                properties.resolveNotifyUrl(),
                properties.resolveEmailSubjectTemplate(),
                properties.resolveCallbackPath(),
                restClientBuilder);
    }
}
