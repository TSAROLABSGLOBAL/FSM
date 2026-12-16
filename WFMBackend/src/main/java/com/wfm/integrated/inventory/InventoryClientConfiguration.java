package com.wfm.integrated.inventory;

import com.wfm.integrated.config.InventoryIntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class InventoryClientConfiguration {

    @Bean
    @ConditionalOnProperty(
            prefix = "wfm.integration.inventory",
            name = "provider",
            havingValue = "noop",
            matchIfMissing = true)
    InventoryClient noOpInventoryClient() {
        return new NoOpInventoryClient();
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "wfm.integration.inventory",
            name = "provider",
            havingValue = "stub")
    InventoryClient stubInventoryClient() {
        return new StubInventoryClient();
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "wfm.integration.inventory",
            name = "provider",
            havingValue = "uim")
    InventoryClient uimInventoryClient(
            InventoryIntegrationProperties properties, RestClient.Builder restClientBuilder) {
        return new UimInventoryClient(properties.uim(), restClientBuilder);
    }
}
