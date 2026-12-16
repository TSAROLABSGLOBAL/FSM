package com.wfm.integrated.common.web;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI wfmOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("WFM Integrated API")
                        .description("Spring Boot backend for wfmIntegrated (Phase 1)")
                        .version("0.1.0"));
    }
}
