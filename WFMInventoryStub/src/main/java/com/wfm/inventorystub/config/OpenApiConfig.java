package com.wfm.inventorystub.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI wfmInventoryStubOpenApi() {
        return new OpenAPI().info(new Info()
                .title("WFMInventoryStub — Oracle UIM 8.0 REST (v4) stub")
                .version("0.1.0")
                .description("In-memory stub of the Oracle UIM Resource Inventory Management REST API "
                        + "(v4) endpoints consumed by WFM Backend for FSM/WFM device integration: "
                        + "search, reserve, confirm/consume, asset tracking and release. "
                        + "Material Inventory under /material-stock searches available materials and "
                        + "reserves, unreserves, confirms, and releases quantities in mi_* tables. "
                        + "Serialized device flows are unchanged."));
    }
}
