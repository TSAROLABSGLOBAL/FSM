package com.wfm.integrated.integration.inventory.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for the WFM Inventory Stub (UIM) integration.
 *
 * <p>{@code base-url} must include the UIM API path, e.g. {@code
 * http://localhost:7001/Inventory/RSOpenAPI/resourceInventoryManagement/v4}.
 */
@ConfigurationProperties(prefix = "wfm.integration.inventory")
public record InventoryProperties(String baseUrl) {}
