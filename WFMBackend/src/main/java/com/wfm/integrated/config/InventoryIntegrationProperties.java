package com.wfm.integrated.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Pluggable inventory / asset reservation. Default {@code provider=noop} disables reservation.
 * Use {@code stub} for local/demo data or {@code uim} for Oracle UIM HTTP.
 */
@ConfigurationProperties(prefix = "wfm.integration.inventory")
public record InventoryIntegrationProperties(
        @DefaultValue("noop") String provider,
        @DefaultValue Uim uim) {

    public record Uim(
            String baseUrl,
            String username,
            String password,
            @DefaultValue("/Inventory/RSOpenAPI/resourceInventoryManagement/v4") String apiPath) {}

    public boolean isEnabled() {
        return provider != null
                && !provider.isBlank()
                && !"noop".equalsIgnoreCase(provider.trim());
    }

    public String normalizeProvider() {
        return provider == null || provider.isBlank() ? "noop" : provider.trim().toLowerCase();
    }
}
